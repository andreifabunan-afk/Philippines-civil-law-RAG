package com.civillaw.rag.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class LegalSearchTools {

    private static final Logger log = LoggerFactory.getLogger(LegalSearchTools.class);

    private final VectorStore vectorStore;
    private final NvidiaRerankingService rerankingService;
    private final JdbcTemplate jdbcTemplate;

    public LegalSearchTools(VectorStore vectorStore,
                            NvidiaRerankingService rerankingService,
                            JdbcTemplate jdbcTemplate) {
        this.vectorStore = vectorStore;
        this.rerankingService = rerankingService;
        this.jdbcTemplate = jdbcTemplate;
    }

    /** TOOL 1: semantic_search — concept-based vector similarity search */
    public String semanticSearch(String query) {
        log.info("[TOOL] semantic_search: {}", query);
        List<Document> docs = vectorStore.similaritySearch(
                SearchRequest.query(query).withTopK(12).withSimilarityThreshold(0.25)
        );
        List<Document> reranked = rerankingService.rerank(query, docs, 5);
        if (reranked.isEmpty()) return "No results found for: " + query;
        return formatDocs(reranked);
    }

    /** TOOL 2: keyword_search — exact term search in document text */
    public String keywordSearch(String keyword) {
        log.info("[TOOL] keyword_search: {}", keyword);
        try {
            List<String> results = jdbcTemplate.queryForList(
                    "SELECT content FROM vector_store WHERE content ILIKE ? ORDER BY LENGTH(content) ASC LIMIT 6",
                    String.class, "%" + keyword + "%"
            );
            if (results.isEmpty()) return "No chunks found containing: " + keyword;
            return results.stream().map(this::cleanContent)
                    .collect(Collectors.joining("\n\n--- NEXT EXCERPT ---\n\n"));
        } catch (Exception e) {
            log.error("keyword_search failed: {}", e.getMessage());
            return "Keyword search failed: " + e.getMessage();
        }
    }

    /** TOOL 3: get_article — fetch a specific article by number */
    public String getArticle(int articleNumber) {
        log.info("[TOOL] get_article: {}", articleNumber);
        try {
            // Primary: exact metadata match (works after re-ingestion with per-article chunking)
            List<String> results = jdbcTemplate.queryForList(
                    "SELECT content FROM vector_store WHERE metadata->>'article_number' = ? LIMIT 3",
                    String.class, String.valueOf(articleNumber)
            );
            // Fallback: regex match in content text
            if (results.isEmpty()) {
                results = jdbcTemplate.queryForList(
                        "SELECT content FROM vector_store WHERE content ~* ? LIMIT 3",
                        String.class, "article\\s+" + articleNumber + "[^0-9]"
                );
            }
            if (results.isEmpty()) return "Article " + articleNumber + " not found in the database.";
            return results.stream().map(this::cleanContent)
                    .collect(Collectors.joining("\n\n--- NEXT EXCERPT ---\n\n"));
        } catch (Exception e) {
            log.error("get_article failed: {}", e.getMessage());
            return "Article lookup failed: " + e.getMessage();
        }
    }

    private String cleanContent(String text) {
        if (text == null) return "";
        // Strip Spanish Civil Code source references at end e.g. (1473a), (n)
        return text.trim()
                .replaceAll("\\(\\d{3,4}[a-z]?\\)\\s*$", "")
                .replaceAll("\\(n\\)\\s*$", "")
                .trim();
    }

    private String formatDocs(List<Document> docs) {
        return docs.stream()
                .map(doc -> {
                    String artNum = (String) doc.getMetadata().get("article_number");
                    String header = (artNum != null) ? "[Article " + artNum + "]\n" : "";
                    return header + cleanContent(doc.getContent());
                })
                .collect(Collectors.joining("\n\n--- NEXT EXCERPT ---\n\n"));
    }
}
