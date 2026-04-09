package com.civillaw.rag.embedding;

import org.springframework.ai.embedding.EmbeddingOptions;

public class NvidiaEmbeddingOptions implements EmbeddingOptions {

    private final String inputType;

    private NvidiaEmbeddingOptions(String inputType) {
        this.inputType = inputType;
    }

    public static NvidiaEmbeddingOptions passage() {
        return new NvidiaEmbeddingOptions("passage");
    }

    public static NvidiaEmbeddingOptions query() {
        return new NvidiaEmbeddingOptions("query");
    }

    public String getInputType() {
        return inputType;
    }
}
