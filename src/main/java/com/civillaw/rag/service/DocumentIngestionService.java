package com.civillaw.rag.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.reader.pdf.config.PdfDocumentReaderConfig;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class DocumentIngestionService {

    private static final Logger log = LoggerFactory.getLogger(DocumentIngestionService.class);

    // Matches article headers in various formats found in Philippine Civil Code PDFs:
    // - "Article 1544. " at start of line
    // - "ARTICLE 298. " after a reference number like "(147)"
    // - "Art. 1544. " abbreviated form
    private static final Pattern ARTICLE_PATTERN =
            Pattern.compile("(?:(?:^|\\n)\\s*|\\)\\s+)(?i)(art(?:icle|\\.)?\\s{0,5})(\\d{1,4})\\s*\\.\\s", Pattern.MULTILINE);

    private final VectorStore vectorStore;
    private final org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    public DocumentIngestionService(VectorStore vectorStore,
                                    org.springframework.jdbc.core.JdbcTemplate jdbcTemplate) {
        this.vectorStore = vectorStore;
        this.jdbcTemplate = jdbcTemplate;
    }

    public String ingestPdf(MultipartFile file) throws IOException {
        Resource resource = file.getResource();
        String sourceName = file.getOriginalFilename();

        // Extract raw text
        String fullText = extractText(resource, file, sourceName);
        if (fullText == null || fullText.isBlank()) {
            return "Warning: No text could be extracted from " + sourceName;
        }

        // Split into per-article chunks
        List<Document> articleChunks = splitByArticle(fullText, sourceName);
        log.info("Split into {} article chunks from: {}", articleChunks.size(), sourceName);

        if (articleChunks.isEmpty()) {
            return "Warning: Could not identify article boundaries in " + sourceName;
        }

        // Store in batches
        storeInBatches(articleChunks);

        log.info("Successfully stored {} article chunks in PGVector.", articleChunks.size());
        return "Ingested " + articleChunks.size() + " article chunks from " + sourceName;
    }

    /**
     * Splits the full text into one Document per Civil Code article.
     * Each document gets the article number in metadata for fast lookup.
     */
    private List<Document> splitByArticle(String text, String sourceName) {
        List<Document> chunks = new ArrayList<>();

        // Normalize whitespace while preserving article boundaries
        String normalized = text
                .replaceAll("[ \\t]{2,}", " ")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();

        Matcher matcher = ARTICLE_PATTERN.matcher(normalized);
        List<int[]> boundaries = new ArrayList<>(); // [start, articleNumber]

        while (matcher.find()) {
            boundaries.add(new int[]{matcher.start(), Integer.parseInt(matcher.group(2))});
        }

        if (boundaries.isEmpty()) {
            // No article markers found — store as single chunk
            Document doc = new Document(normalized);
            doc.getMetadata().put("source", sourceName);
            doc.getMetadata().put("chunk_level", "article");
            chunks.add(doc);
            return chunks;
        }

        // Extract text between consecutive article boundaries
        for (int i = 0; i < boundaries.size(); i++) {
            int start = boundaries.get(i)[0];
            int articleNum = boundaries.get(i)[1];
            int end = (i + 1 < boundaries.size()) ? boundaries.get(i + 1)[0] : normalized.length();

            String articleText = normalized.substring(start, end).trim();

            // Skip very short fragments (likely false matches)
            if (articleText.length() < 30) continue;

            // Remove trailing Spanish source reference e.g. (1473a) or (n)
            articleText = articleText
                    .replaceAll("\\(\\d{3,4}[a-z]?\\)\\s*$", "")
                    .replaceAll("\\(n\\)\\s*$", "")
                    .trim();

            Document doc = new Document(articleText);
            doc.getMetadata().put("source", sourceName);
            doc.getMetadata().put("chunk_level", "article");
            doc.getMetadata().put("article_number", String.valueOf(articleNum));
            chunks.add(doc);
        }

        return chunks;
    }

    private String extractText(Resource resource, MultipartFile file, String sourceName) throws IOException {
        // Try Spring AI reader first
        try {
            PdfDocumentReaderConfig config = PdfDocumentReaderConfig.builder()
                    .withPagesPerDocument(50).build();
            PagePdfDocumentReader reader = new PagePdfDocumentReader(resource, config);
            List<org.springframework.ai.document.Document> docs = reader.get();
            String text = docs.stream()
                    .map(org.springframework.ai.document.Document::getContent)
                    .filter(c -> c != null && !c.isBlank())
                    .reduce("", (a, b) -> a + "\n\n" + b);
            if (!text.isBlank()) {
                log.info("Spring AI reader extracted {} chars from {}", text.length(), sourceName);
                return text;
            }
        } catch (Exception e) {
            log.warn("Spring AI reader failed: {}", e.getMessage());
        }

        // Fallback: PDFBox direct extraction
        try (PDDocument pdDoc = Loader.loadPDF(file.getBytes())) {
            PDFTextStripper stripper = new PDFTextStripper();
            String text = stripper.getText(pdDoc);
            log.info("PDFBox extracted {} chars from {}", text.length(), sourceName);
            return text;
        } catch (Exception e) {
            log.error("PDFBox extraction failed: {}", e.getMessage());
            return null;
        }
    }

    private void storeInBatches(List<Document> chunks) {
        // Get already-stored article numbers to skip on resume
        Set<String> alreadyStored;
        try {
            alreadyStored = new HashSet<>(jdbcTemplate.queryForList(
                    "SELECT metadata->>'article_number' FROM vector_store WHERE metadata->>'article_number' IS NOT NULL",
                    String.class));
        } catch (Exception e) {
            alreadyStored = new HashSet<>();
        }

        final Set<String> finalAlreadyStored = alreadyStored;
        List<Document> toStore = chunks.stream()
                .filter(doc -> {
                    String artNum = (String) doc.getMetadata().get("article_number");
                    return artNum == null || !finalAlreadyStored.contains(artNum);
                })
                .toList();

        log.info("Storing {} new chunks ({} already in DB, skipping)", toStore.size(), chunks.size() - toStore.size());

        int batchSize = 20;
        int stored = 0;
        for (int i = 0; i < toStore.size(); i += batchSize) {
            List<Document> batch = toStore.subList(i, Math.min(i + batchSize, toStore.size()));
            vectorStore.add(batch);
            stored += batch.size();
            log.info("Stored {}/{} article chunks...", stored, toStore.size());
        }
    }
}
