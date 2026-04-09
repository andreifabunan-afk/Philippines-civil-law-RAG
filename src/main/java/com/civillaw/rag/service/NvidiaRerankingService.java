package com.civillaw.rag.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Calls NVIDIA's reranker model to score each retrieved chunk against the query.
 * This is the second-stage filter after vector similarity search — it catches
 * chunks that are topically close but don't actually answer the question.
 */
@Service
public class NvidiaRerankingService {

    private static final Logger log = LoggerFactory.getLogger(NvidiaRerankingService.class);
    private static final String RERANK_MODEL = "nvidia/rerank-qa-mistral-4b";

    private final RestClient restClient;

    public NvidiaRerankingService(@Value("${spring.ai.openai.api-key}") String apiKey) {
        this.restClient = RestClient.builder()
                .baseUrl("https://ai.api.nvidia.com/v1/retrieval/nvidia/reranking")
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .defaultHeader("Content-Type", "application/json")
                .build();
    }

    /**
     * Reranks the given documents against the query and returns the top-k most relevant ones.
     * Chunks scoring below the threshold are dropped even if within topK.
     */
    public List<Document> rerank(String query, List<Document> documents, int topK) {
        return rerank(query, documents, topK, -11.0);
    }

    public List<Document> rerank(String query, List<Document> documents, int topK, double scoreThreshold) {
        if (documents.isEmpty()) return documents;

        List<Map<String, String>> passages = documents.stream()
                .map(doc -> Map.of("text", doc.getContent()))
                .toList();

        var body = Map.of(
                "model", RERANK_MODEL,
                "query", Map.of("text", query),
                "passages", passages
        );

        try {
            RerankResponse response = restClient.post()
                    .body(body)
                    .retrieve()
                    .body(RerankResponse.class);

            if (response == null || response.rankings() == null) {
                log.warn("Reranker returned null response, using original order");
                return documents.subList(0, Math.min(topK, documents.size()));
            }

            // Sort by score desc, filter by threshold, take topK
            List<Document> reranked = response.rankings().stream()
                    .sorted(Comparator.comparingDouble(RankResult::logit).reversed())
                    .peek(r -> log.info("  Chunk[{}] score={}", r.index(), r.logit()))
                    .filter(r -> r.logit() >= scoreThreshold)
                    .limit(topK)
                    .map(r -> documents.get(r.index()))
                    .toList();

            // Fallback: if threshold filtered everything, return top 2 regardless
            if (reranked.isEmpty()) {
                reranked = response.rankings().stream()
                        .sorted(Comparator.comparingDouble(RankResult::logit).reversed())
                        .limit(2)
                        .map(r -> documents.get(r.index()))
                        .toList();
            }

            log.info("Reranked {} docs → kept {} (threshold={})", documents.size(), reranked.size(), scoreThreshold);
            return reranked;

        } catch (Exception e) {
            log.warn("Reranking failed ({}), falling back to original order", e.getMessage());
            return documents.subList(0, Math.min(topK, documents.size()));
        }
    }

    record RerankResponse(List<RankResult> rankings) {}
    record RankResult(int index, double logit) {}
}
