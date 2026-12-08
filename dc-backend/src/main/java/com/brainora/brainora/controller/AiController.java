package com.brainora.brainora.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.brainora.brainora.service.AiService;

@RestController
@RequestMapping("/api/ai")
public class AiController {

    public record AskRequest(String prompt, List<Long> resourceIds) {
    }

    private final AiService aiService;

    public AiController(AiService aiService) {
        this.aiService = aiService;
    }

    @GetMapping("/status")
    public AiService.AiStatus status(
            @RequestHeader(value = "X-AI-API-Key", required = false) String apiKeyHeader
    ) {
        return aiService.getStatus(apiKeyHeader);
    }

    @PostMapping("/ask")
    public AiService.AiResponse ask(
            @RequestBody AskRequest request,
            @RequestHeader(value = "X-AI-API-Key", required = false) String apiKeyHeader
    ) {
        return aiService.ask(request.prompt(), request.resourceIds(), apiKeyHeader);
    }
}
