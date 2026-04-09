package com.civillaw.rag.model;

public class ChatRequest {
    private String question;
    private boolean debate = false;

    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }
    public boolean isDebate() { return debate; }
    public void setDebate(boolean debate) { this.debate = debate; }
}
