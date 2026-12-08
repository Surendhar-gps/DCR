package com.brainora.brainora.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.brainora.brainora.service.AiService;
import com.brainora.brainora.service.AiToolsService;

@RestController
@RequestMapping("/api/ai")
public class AiController {

    public record AskRequest(
            String prompt,
            List<Long> resourceIds,
            List<AiService.HistoryTurn> history,
            String timezone
    ) {
    }

    public record ExecuteActionRequest(Map<String, Object> edits) {
    }

    private final AiService aiService;
    private final AiToolsService aiToolsService;

    public AiController(AiService aiService, AiToolsService aiToolsService) {
        this.aiService = aiService;
        this.aiToolsService = aiToolsService;
    }

    @GetMapping("/status")
    public AiService.AiStatus status() {
        return aiService.getStatus();
    }

    @PostMapping("/ask")
    public AiService.AiResponse ask(
            @RequestBody AskRequest request,
            Authentication authentication
    ) {
        return aiService.ask(
                authentication.getName(),
                request.prompt(),
                request.resourceIds(),
                request.history(),
                request.timezone()
        );
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(
            @RequestBody AskRequest request,
            Authentication authentication
    ) {
        return aiService.streamAsk(
                authentication.getName(),
                request.prompt(),
                request.resourceIds(),
                request.history(),
                request.timezone()
        );
    }

    @PostMapping("/actions/{actionId}/execute")
    public Map<String, Object> executeAction(
            @PathVariable String actionId,
            @RequestBody(required = false) ExecuteActionRequest request,
            Authentication authentication
    ) {
        return aiToolsService.executePendingAction(
                authentication.getName(),
                actionId,
                request == null ? Map.of() : request.edits()
        );
    }

    @PostMapping("/actions/{actionId}/cancel")
    public Map<String, Object> cancelAction(
            @PathVariable String actionId,
            Authentication authentication
    ) {
        aiToolsService.cancelPendingAction(authentication.getName(), actionId);
        return Map.of("cancelled", true);
    }
}
