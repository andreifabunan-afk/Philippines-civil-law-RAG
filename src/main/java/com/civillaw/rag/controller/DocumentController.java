package com.civillaw.rag.controller;

import com.civillaw.rag.service.DocumentIngestionService;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/documents")
public class DocumentController {

    private final DocumentIngestionService ingestionService;
    private final JdbcTemplate jdbcTemplate;

    public DocumentController(DocumentIngestionService ingestionService, JdbcTemplate jdbcTemplate) {
        this.ingestionService = ingestionService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostMapping("/upload")
    public ResponseEntity<Map<String, String>> uploadPdf(@RequestParam("file") MultipartFile file) {
        if (file.isEmpty() || !file.getOriginalFilename().endsWith(".pdf")) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Please upload a valid PDF file."));
        }
        try {
            String result = ingestionService.ingestPdf(file);
            return ResponseEntity.ok(Map.of("message", result));
        } catch (IOException e) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to process PDF: " + e.getMessage()));
        }
    }

    @GetMapping("/list")
    public ResponseEntity<Map<String, Object>> listChunks(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(required = false) String article) {

        int offset = (page - 1) * size;

        List<Map<String, Object>> chunks;
        int total;

        if (article != null && !article.isBlank()) {
            // Filter by specific article number
            chunks = jdbcTemplate.queryForList(
                    "SELECT metadata->>'article_number' as article_number, " +
                    "LEFT(content, 300) as preview, LENGTH(content) as length " +
                    "FROM vector_store WHERE metadata->>'article_number' = ? " +
                    "ORDER BY CAST(metadata->>'article_number' AS INTEGER) LIMIT ? OFFSET ?",
                    article, size, offset);
            total = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM vector_store WHERE metadata->>'article_number' = ?",
                    Integer.class, article);
        } else {
            chunks = jdbcTemplate.queryForList(
                    "SELECT metadata->>'article_number' as article_number, " +
                    "LEFT(content, 300) as preview, LENGTH(content) as length " +
                    "FROM vector_store " +
                    "ORDER BY CAST(NULLIF(metadata->>'article_number','') AS INTEGER) NULLS LAST " +
                    "LIMIT ? OFFSET ?",
                    size, offset);
            total = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM vector_store", Integer.class);
        }

        return ResponseEntity.ok(Map.of(
                "total", total,
                "page", page,
                "size", size,
                "pages", (int) Math.ceil((double) total / size),
                "chunks", chunks
        ));
    }
}
