package com.civillaw.rag.service;

import com.civillaw.rag.model.ChatResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class LegalQueryService {

    private static final Logger log = LoggerFactory.getLogger(LegalQueryService.class);

    private final ChatClient chatClient;
    private final LegalSearchTools tools;
    private final LegalDebateService debateService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public LegalQueryService(ChatClient chatClient, LegalSearchTools tools,
                             LegalDebateService debateService) {
        this.chatClient = chatClient;
        this.tools = tools;
        this.debateService = debateService;
    }

    // Tool definitions shown to the agent
    private static final String TOOLS_DESCRIPTION = """
            You have access to these tools to retrieve information from the Philippine Civil Code database:

            1. semantic_search(query: string)
               - Finds relevant passages using semantic similarity
               - Use for concept-based questions (e.g., "obligations of a depositary", "fortuitous event defense")

            2. keyword_search(keyword: string)
               - Finds passages containing exact legal terms or phrases
               - Use for specific legal terms of art (e.g., "fortuitous event", "Registry of Property", "good faith")

            3. get_article(article_number: integer)
               - Retrieves the text of a specific article by number
               - Use when the question mentions a specific article number (e.g., Article 1544, Article 1174)

            To call a tool, respond with ONLY a JSON object in this exact format:
            {"tool": "tool_name", "args": {"param": "value"}}

            You may call multiple tools sequentially. After gathering enough information, respond with:
            {"tool": "answer", "args": {"response": "your complete answer here"}}
            """;

    private static final String AGENT_SYSTEM = """
            You are a legal research agent for the Philippine Civil Code.
            Gather relevant legal provisions using tools, then answer accurately.
            
            Article numbering rule: The article number is always "Article XXXX." at the start of a provision.
            Ignore any numbers in parentheses at the end of provisions — those are internal references only.
            
            RULES:
            - Use at least one tool before answering
            - Call get_article when a specific article number is mentioned in the question
            - Call keyword_search for specific legal terms
            - Call semantic_search for concept-based retrieval
            - Only cite article numbers from "Article XXXX." labels
            - End answers with: "Note: This is for informational purposes only and is not legal advice."
            """;

    private static final String ANSWER_SYSTEM = """
            You are a legal reference assistant for the Civil Code of the Philippines.
            
            Article numbering rule: The article number is always "Article XXXX." at the start.
            Numbers in parentheses at the end like (1473) are internal cross-references — ignore them when citing.
            
            RULES:
            1. Answer based ONLY on the retrieved context.
            2. Restate the key facts briefly.
            3. Cite only article numbers from "Article XXXX." labels in the context.
            4. Quote the provision, then apply it to the facts.
            5. End with: "Note: This is for informational purposes only and is not legal advice."
            """;

    public ChatResponse answer(String question) {
        return answer(question, false);
    }

    public ChatResponse answer(String question, boolean debateMode) {
        log.info("Agentic RAG starting for: {} (debate={})", question, debateMode);

        // --- Agentic loop ---
        StringBuilder retrievedContext = new StringBuilder();
        List<String> toolsUsed = new ArrayList<>();
        int maxIterations = 5;

        String agentPrompt = TOOLS_DESCRIPTION + "\n\nQuestion: " + question +
                "\n\nDecide which tool(s) to call first to answer this question.";

        for (int i = 0; i < maxIterations; i++) {
            String agentResponse = chatClient.prompt()
                    .system(AGENT_SYSTEM)
                    .user(agentPrompt)
                    .call()
                    .content();

            log.info("Agent iteration {}: {}", i + 1, agentResponse);

            // Parse tool call from agent response
            ToolCall toolCall = parseToolCall(agentResponse);
            if (toolCall == null) {
                log.warn("Could not parse tool call, stopping agent loop");
                break;
            }

            // Agent decided it has enough info
            if ("answer".equals(toolCall.tool())) {
                if (debateMode) {
                    log.info("Debate mode: agent has context, sending to panel...");
                    LegalDebateService.DebateResult result = debateService.debate(question, retrievedContext.toString());
                    return new ChatResponse(result.finalAnswer(), List.of("Civil Code of the Philippines"), result.panelAnswers());
                }
                String finalAnswer = toolCall.args().getOrDefault("response", agentResponse);
                return new ChatResponse(finalAnswer, List.of("Civil Code of the Philippines"));
            }

            // Execute the tool
            String toolResult = executeTool(toolCall);
            toolsUsed.add(toolCall.tool() + "(" + toolCall.args() + ")");
            retrievedContext.append("\n\n[Result from ").append(toolCall.tool()).append("]\n").append(toolResult);

            log.info("Tool {} returned {} chars", toolCall.tool(), toolResult.length());

            // Update prompt with results and ask agent what to do next
            agentPrompt = TOOLS_DESCRIPTION +
                    "\n\nOriginal Question: " + question +
                    "\n\nRetrieved so far:\n" + retrievedContext +
                    "\n\nDo you need to call another tool, or do you have enough information to answer? " +
                    "If you have enough, call the 'answer' tool with your complete response.";
        }

        // If agent loop exhausted without answering, synthesize from collected context
        log.info("Agent loop complete. Tools used: {}. Synthesizing answer.", toolsUsed);

        if (retrievedContext.isEmpty()) {
            String fallback = tools.semanticSearch(question);
            retrievedContext.append(fallback);
        }

        // --- Debate mode: run multi-model panel ---
        if (debateMode) {
            log.info("Debate mode: sending context to panel...");
            LegalDebateService.DebateResult result = debateService.debate(question, retrievedContext.toString());
            return new ChatResponse(result.finalAnswer(), List.of("Civil Code of the Philippines"), result.panelAnswers());
        }

        // --- Standard mode: single model synthesis ---

        String finalAnswer = chatClient.prompt()
                .system(ANSWER_SYSTEM)
                .user("""
                        RETRIEVED CONTEXT:
                        ===BEGIN===
                        %s
                        ===END===
                        
                        QUESTION: %s
                        
                        Instructions:
                        1. Briefly restate the key facts.
                        2. Identify and apply the relevant article(s) from the context.
                        3. State a clear conclusion.
                        """.formatted(retrievedContext.toString(), question))
                .call()
                .content();

        return new ChatResponse(finalAnswer, List.of("Civil Code of the Philippines"));
    }

    private ToolCall parseToolCall(String response) {
        try {
            // Find JSON in the response
            Pattern jsonPattern = Pattern.compile("\\{[^{}]*\"tool\"[^{}]*\\}", Pattern.DOTALL);
            Matcher matcher = jsonPattern.matcher(response);
            if (!matcher.find()) return null;

            JsonNode node = objectMapper.readTree(matcher.group());
            String tool = node.get("tool").asText();
            Map<String, String> args = new HashMap<>();

            JsonNode argsNode = node.get("args");
            if (argsNode != null) {
                argsNode.fields().forEachRemaining(e -> args.put(e.getKey(), e.getValue().asText()));
            }
            return new ToolCall(tool, args);
        } catch (Exception e) {
            log.warn("Failed to parse tool call from: {}", response);
            return null;
        }
    }

    private String executeTool(ToolCall call) {
        return switch (call.tool()) {
            case "semantic_search" -> tools.semanticSearch(
                    call.args().getOrDefault("query", ""));
            case "keyword_search" -> tools.keywordSearch(
                    call.args().getOrDefault("keyword", ""));
            case "get_article" -> {
                try {
                    int num = Integer.parseInt(call.args().getOrDefault("article_number", "0"));
                    yield tools.getArticle(num);
                } catch (NumberFormatException e) {
                    yield "Invalid article number: " + call.args().get("article_number");
                }
            }
            default -> "Unknown tool: " + call.tool();
        };
    }

    record ToolCall(String tool, Map<String, String> args) {}
}
