package com.brainora.brainora.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.brainora.brainora.entity.ChatConversation;

public interface ChatConversationRepository extends JpaRepository<ChatConversation, Long> {

    Optional<ChatConversation> findByUserOneIdAndUserTwoId(Long userOneId, Long userTwoId);

    List<ChatConversation> findByUserOneIdOrUserTwoIdOrderByUpdatedAtDesc(Long userOneId, Long userTwoId);
}
