package com.civillaw.rag.model;

import java.util.List;
import java.util.Map;

public class ChatResponse {
    private String answer;
    private List<String> sources;
    private Map<String, String> panelAnswers; // null when debate mode is off

    public ChatResponse(String answer, List<String> sources) {
        this.answer = answer;
        this.sources = sources;
    }

    public ChatResponse(String answer, List<String> sources, Map<String, String> panelAnswers) {
        this.answer = answer;
        this.sources = sources;
        this.panelAnswers = panelAnswers;
    }

    public String getAnswer() { return answer; }
    public List<String> getSources() { return sources; }
    public Map<String, String> getPanelAnswers() { return panelAnswers; }
}
