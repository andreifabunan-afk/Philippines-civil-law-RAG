package com.civillaw.rag.embedding;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

@Primary
@Component
public class NvidiaEmbeddingModel implements EmbeddingModel {

    private static final String MODEL = "nvidia/nv-embedqa-e5-v5";

    private final RestClient restClient;

    public NvidiaEmbeddingModel(@Value("${spring.ai.openai.api-key}") String apiKey) {
        this.restClient = RestClient.builder()
            .baseUrl("https://integrate.api.nvidia.com/v1/embeddings")
            .defaultHeader("Authorization", "Bearer " + apiKey)
            .defaultHeader("Content-Type", "application/json")
            .build();
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        // Use 'query' type when no specific options provided (similarity search),
        // 'passage' type when explicitly set (document storage)
        String inputType = "query";
        if (request.getOptions() instanceof NvidiaEmbeddingOptions opts) {
            inputType = opts.getInputType();
        }

        var body = Map.of(
            "model", MODEL,
            "input", request.getInstructions(),
            "input_type", inputType,
            "encoding_format", "float",
            "truncate", "END"
        );

        var response = restClient.post()
            .body(body)
            .retrieve()
            .body(NvidiaEmbeddingResponse.class);

        List<Embedding> embeddings = response.data().stream()
            .map(d -> new Embedding(d.embedding(), d.index()))
            .toList();

        return new EmbeddingResponse(embeddings);
    }

    // embed(Document) — used when storing chunks into vector store
    @Override
    public List<Double> embed(Document document) {
        var req = new EmbeddingRequest(List.of(document.getContent()), NvidiaEmbeddingOptions.passage());
        return call(req).getResult().getOutput();
    }

    record NvidiaEmbeddingResponse(List<EmbeddingData> data) {}
    record EmbeddingData(List<Double> embedding, int index) {}
}
