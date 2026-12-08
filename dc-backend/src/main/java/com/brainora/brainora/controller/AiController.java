package com.brainora.brainora.controller;

import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.brainora.brainora.service.AiService;

@RestController
@RequestMapping("/api/ai")
public class AiController {

    public record AskRequest(
            String prompt,
            List<Long> resourceIds,
            List<AiService.HistoryTurn> history
    ) {
    }

    private final AiService aiService;

    public AiController(AiService aiService) {
        this.aiService = aiService;
    }

    @GetMapping("/status")
    public AiService.AiStatus status() {
        return aiService.getStatus();
    }

    @PostMapping("/ask")
    public AiService.AiResponse ask(@RequestBody AskRequest request) {
        return aiService.ask(request.prompt(), request.resourceIds(), request.history());
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestBody AskRequest request) {
        return aiService.streamAsk(request.prompt(), request.resourceIds(), request.history());
    }
}
