package com.brainora.brainora.service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AiRateLimiterService {

    private static final Logger log = LoggerFactory.getLogger(AiRateLimiterService.class);
    private static final long WINDOW_MS = 60_000L;
    private static final int MAX_CHATS_PER_MINUTE = 30;
    private static final int MAX_ACTIONS_PER_MINUTE = 20;

    private final Map<String, Deque<Long>> chatBuckets = new ConcurrentHashMap<>();
    private final Map<String, Deque<Long>> actionBuckets = new ConcurrentHashMap<>();

    public void checkChatLimit(String userEmail) {
        if (!allow(chatBuckets, userEmail, MAX_CHATS_PER_MINUTE)) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "You are sending messages too quickly. Please wait a few seconds and try again."
            );
        }
    }

    public void checkActionLimit(String userEmail) {
        if (!allow(actionBuckets, userEmail, MAX_ACTIONS_PER_MINUTE)) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too many actions performed in a short time. Please wait a minute before trying again."
            );
        }
    }

    public void logAction(String userEmail, String tool, Map<String, Object> args, String outcome) {
        log.info("AI_ACTION user={} tool={} args={} outcome={}", userEmail, tool, args, outcome);
    }

    private static boolean allow(Map<String, Deque<Long>> buckets, String key, int maxAllowed) {
        if (key == null || key.isBlank()) return true;
        long now = System.currentTimeMillis();
        Deque<Long> deque = buckets.computeIfAbsent(key.toLowerCase(), ignored -> new ArrayDeque<>());
        synchronized (deque) {
            while (!deque.isEmpty() && now - deque.peekFirst() > WINDOW_MS) {
                deque.pollFirst();
            }
            if (deque.size() >= maxAllowed) {
                return false;
            }
            deque.addLast(now);
            return true;
        }
    }
}
