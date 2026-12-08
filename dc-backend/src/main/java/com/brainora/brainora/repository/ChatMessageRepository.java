package com.brainora.brainora.repository;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.brainora.brainora.entity.ChatMessage;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    @Query("""
            SELECT m FROM ChatMessage m
            WHERE m.conversationId = :conversationId
              AND (m.expiresAt IS NULL OR m.expiresAt > :now)
            ORDER BY m.createdAt ASC, m.id ASC
            """)
    List<ChatMessage> findActiveMessages(
            @Param("conversationId") Long conversationId,
            @Param("now") LocalDateTime now
    );

    @Modifying
    @Query("DELETE FROM ChatMessage m WHERE m.expiresAt IS NOT NULL AND m.expiresAt <= :now")
    int deleteExpired(@Param("now") LocalDateTime now);
}
