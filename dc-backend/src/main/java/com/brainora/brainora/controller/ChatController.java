package com.brainora.brainora.controller;

import java.util.List;
import java.util.Map;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.brainora.brainora.service.ChatService;

@RestController
@RequestMapping("/api")
public class ChatController {

    public record SendMessageRequest(
            Long recipientId,
            String content,
            List<Long> taggedResourceIds
    ) {
    }

    public record EditMessageRequest(String content) {
    }

    public record DisappearingRequest(Integer disappearAfterSeconds) {
    }

    public record PinRequest(String pin) {
    }

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @GetMapping("/users")
    public List<ChatService.UserSummary> listUsers(Authentication authentication) {
        return chatService.listUsers(authentication.getName());
    }

    @GetMapping("/chat/conversations")
    public List<ChatService.ConversationSummary> conversations(Authentication authentication) {
        return chatService.getConversations(authentication.getName());
    }

    @GetMapping("/chat/messages/{otherUserId}")
    public ChatService.ThreadView getThread(
            @PathVariable Long otherUserId,
            Authentication authentication
    ) {
        return chatService.getThread(authentication.getName(), otherUserId);
    }

    @PostMapping("/chat/messages")
    public ChatService.MessageView sendMessage(
            @RequestBody SendMessageRequest request,
            Authentication authentication
    ) {
        return chatService.sendMessage(
                authentication.getName(),
                request.recipientId(),
                request.content(),
                request.taggedResourceIds()
        );
    }

    @PatchMapping("/chat/messages/{messageId}")
    public ChatService.MessageView editMessage(
            @PathVariable Long messageId,
            @RequestBody EditMessageRequest request,
            Authentication authentication
    ) {
        return chatService.editMessage(authentication.getName(), messageId, request.content());
    }

    @DeleteMapping("/chat/messages/{messageId}")
    public void deleteMessage(
            @PathVariable Long messageId,
            Authentication authentication
    ) {
        chatService.deleteMessage(authentication.getName(), messageId);
    }

    @PatchMapping("/chat/conversations/{otherUserId}/disappearing")
    public ChatService.ConversationSummary setDisappearing(
            @PathVariable Long otherUserId,
            @RequestBody DisappearingRequest request,
            Authentication authentication
    ) {
        return chatService.setDisappearingTimer(
                authentication.getName(),
                otherUserId,
                request.disappearAfterSeconds()
        );
    }

    @PostMapping("/chat/conversations/{otherUserId}/lock")
    public Map<String, Object> lockChat(
            @PathVariable Long otherUserId,
            @RequestBody PinRequest request,
            Authentication authentication
    ) {
        return chatService.lockChat(authentication.getName(), otherUserId, request.pin());
    }

    @PostMapping("/chat/conversations/{otherUserId}/lock/verify")
    public Map<String, Object> verifyLock(
            @PathVariable Long otherUserId,
            @RequestBody PinRequest request,
            Authentication authentication
    ) {
        return chatService.verifyLock(authentication.getName(), otherUserId, request.pin());
    }

    @PostMapping("/chat/conversations/{otherUserId}/unlock")
    public Map<String, Object> removeLock(
            @PathVariable Long otherUserId,
            @RequestBody PinRequest request,
            Authentication authentication
    ) {
        return chatService.removeLock(authentication.getName(), otherUserId, request.pin());
    }
}
