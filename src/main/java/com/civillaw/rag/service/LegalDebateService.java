package com.civillaw.rag.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Multi-model debate panel for legal analysis.
 * Each panelist analyzes the same Civil Code context from a different perspective,
 * then a judge model synthesizes the best answer.
 */
@Service
public class LegalDebateService {

    private static final Logger log = LoggerFactory.getLogger(LegalDebateService.class);

    private final RestClient restClient;
    private final ExecutorService executor = Executors.newFixedThreadPool(4);

    // Panel models — all available on NVIDIA NIM with the same API key
    private static final String LLAMA_70B   = "meta/llama-3.1-70b-instruct";
    private static final String MISTRAL     = "mistralai/mixtral-8x7b-instruct-v0.1"; // Pragmatist
    private static final String GEMMA       = "google/gemma-2-9b-it";               // smaller gemma, no system role issue
    private static final String LLAMA_8B    = "meta/llama-3.1-8b-instruct";
    private static final String JUDGE_MODEL = "meta/llama-3.1-70b-instruct";        // use 70b as judge

    public LegalDebateService(@Value("${spring.ai.openai.api-key}") String apiKey) {
        this.restClient = RestClient.builder()
                .baseUrl("https://integrate.api.nvidia.com/v1/chat/completions")
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .defaultHeader("Content-Type", "application/json")
                .build();
    }

    public record DebateResult(String finalAnswer, Map<String, String> panelAnswers) {}

    /**
     * Runs the full debate: 4 panelists analyze in parallel, judge synthesizes.
     */
    public DebateResult debate(String question, String retrievedContext) {
        String contextBlock = """
                RETRIEVED CONTEXT (Philippine Civil Code excerpts):
                ===BEGIN===
                %s
                ===END===
                
                QUESTION: %s
                """.formatted(retrievedContext, question);

        // Run all 4 panelists in parallel
        CompletableFuture<String> llama70bFuture = CompletableFuture.supplyAsync(
                () -> callModel(LLAMA_70B, strictTextualistPrompt(), contextBlock), executor);

        CompletableFuture<String> mistralFuture = CompletableFuture.supplyAsync(
                () -> callModel(MISTRAL, pragmatistPrompt(), contextBlock), executor);

        CompletableFuture<String> gemmaFuture = CompletableFuture.supplyAsync(
                () -> callModel(GEMMA, devilsAdvocatePrompt(), contextBlock), executor);

        CompletableFuture<String> llama8bFuture = CompletableFuture.supplyAsync(
                () -> callModel(LLAMA_8B, baselinePrompt(), contextBlock), executor);

        // Wait for all panelists
        String llama70bAnswer = safeGet(llama70bFuture, "Llama-70B");
        String mistralAnswer  = safeGet(mistralFuture,  "Mistral");
        String gemmaAnswer    = safeGet(gemmaFuture,    "Gemma");
        String llama8bAnswer  = safeGet(llama8bFuture,  "Llama-8B");

        log.info("All panelists responded. Sending to judge...");

        Map<String, String> panelAnswers = Map.of(
                "Llama-70B (Strict Textualist)", llama70bAnswer,
                "Mistral (Pragmatist)", mistralAnswer,
                "Gemma (Devil's Advocate)", gemmaAnswer,
                "Llama-8B (Baseline)", llama8bAnswer
        );

        // Judge synthesizes
        String judgePrompt = """
                You are a senior Philippine legal expert and judge.
                Four legal analysts have independently analyzed the same question using the same Civil Code excerpts.
                Your task is to synthesize their analyses into the single most accurate, complete, and well-reasoned answer.
                
                ORIGINAL QUESTION: %s
                
                RETRIEVED CIVIL CODE CONTEXT:
                %s
                
                === ANALYST 1 (Strict Textualist - Llama-70B) ===
                %s
                
                === ANALYST 2 (Pragmatist - Mistral) ===
                %s
                
                === ANALYST 3 (Devil's Advocate - Gemma) ===
                %s
                
                === ANALYST 4 (Baseline - Llama-8B) ===
                %s
                
                Synthesize the best answer by:
                1. Identifying where all analysts agree (high confidence)
                2. Resolving disagreements using the Civil Code text
                3. Incorporating valid counterarguments from the devil's advocate
                4. Providing a clear, structured final answer
                
                End with: "Note: This is for informational purposes only and is not legal advice."
                """.formatted(question, retrievedContext,
                        llama70bAnswer, mistralAnswer, gemmaAnswer, llama8bAnswer);

        String finalAnswer = callModel(JUDGE_MODEL, "You are a senior Philippine legal expert synthesizing multiple legal analyses.", judgePrompt);

        return new DebateResult(finalAnswer, panelAnswers);
    }

    private String callModel(String model, String systemPrompt, String userPrompt) {
        try {
            // Gemma doesn't support system role — prepend it to user message instead
            List<Map<String, String>> messages;
            if (model.startsWith("google/")) {
                messages = List.of(Map.of("role", "user",
                        "content", systemPrompt + "\n\n" + userPrompt));
            } else {
                messages = List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userPrompt)
                );
            }

            var body = Map.of(
                    "model", model,
                    "messages", messages,
                    "temperature", 0.1,
                    "max_tokens", 1024
            );

            var response = restClient.post()
                    .body(body)
                    .retrieve()
                    .body(NvidiaResponse.class);

            if (response != null && response.choices() != null && !response.choices().isEmpty()) {
                return response.choices().get(0).message().content();
            }
            return "No response from " + model;
        } catch (Exception e) {
            log.error("Model {} failed: {}", model, e.getMessage());
            return "Error from " + model + ": " + e.getMessage();
        }
    }

    private String safeGet(CompletableFuture<String> future, String name) {
        try {
            return future.get();
        } catch (Exception e) {
            log.error("Panelist {} failed: {}", name, e.getMessage());
            return "Panelist " + name + " failed to respond.";
        }
    }

    private String strictTextualistPrompt() {
        return """
                You are a strict legal textualist analyzing Philippine Civil Code questions.
                Apply the law exactly as written — no inference beyond the literal text.
                Article numbering rule: cite only "Article XXXX." labels, never parenthetical numbers at the end.
                Be precise, cite specific articles, and state what the law literally says.
                """;
    }

    private String pragmatistPrompt() {
        return """
                You are a pragmatic legal analyst focusing on practical outcomes under the Philippine Civil Code.
                Consider the real-world implications and how courts typically apply these provisions.
                Article numbering rule: cite only "Article XXXX." labels, never parenthetical numbers at the end.
                Balance strict legal text with equitable considerations.
                """;
    }

    private String devilsAdvocatePrompt() {
        return """
                You are a devil's advocate legal analyst for Philippine Civil Code questions.
                Your job is to find counterarguments, exceptions, and edge cases that challenge the obvious answer.
                Article numbering rule: cite only "Article XXXX." labels, never parenthetical numbers at the end.
                Identify weaknesses in the straightforward interpretation and present alternative readings.
                """;
    }

    private String baselinePrompt() {
        return """
                You are a legal assistant analyzing Philippine Civil Code questions.
                Provide a clear, straightforward analysis based on the retrieved Civil Code provisions.
                Article numbering rule: cite only "Article XXXX." labels, never parenthetical numbers at the end.
                """;
    }

    record NvidiaResponse(List<Choice> choices) {}
    record Choice(Message message) {}
    record Message(String content) {}
}
