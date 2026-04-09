package com.civillaw.rag.controller;

import com.civillaw.rag.model.ChatRequest;
import com.civillaw.rag.model.ChatResponse;
import com.civillaw.rag.service.LegalQueryService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/legal")
@CrossOrigin(origins = "*")
public class LegalQueryController {

    private final LegalQueryService legalQueryService;

    public LegalQueryController(LegalQueryService legalQueryService) {
        this.legalQueryService = legalQueryService;
    }

    @PostMapping("/ask")
    public ResponseEntity<ChatResponse> ask(@RequestBody ChatRequest request) {
        if (request.getQuestion() == null || request.getQuestion().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        ChatResponse response = legalQueryService.answer(request.getQuestion(), request.isDebate());
        return ResponseEntity.ok(response);
    }
}
