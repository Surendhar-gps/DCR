package com.brainora.brainora.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.ChatConversation;
import com.brainora.brainora.entity.ChatMessage;
import com.brainora.brainora.entity.StudyResource;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.ChatConversationRepository;
import com.brainora.brainora.repository.ChatMessageRepository;
import com.brainora.brainora.repository.StudyResourceRepository;
import com.brainora.brainora.repository.UserRepository;

@Service
public class ChatService {

    public record UserSummary(
            Long id,
            String name,
            String email,
            String campus
    ) {
    }

    public record TaggedResourceView(
            Long id,
            String title,
            String originalFilename
    ) {
    }

    public record MessageView(
            Long id,
            Long senderId,
            String senderName,
            boolean mine,
            String content,
            List<TaggedResourceView> taggedResources,
            LocalDateTime createdAt,
            LocalDateTime expiresAt
    ) {
    }

    public record ConversationSummary(
            Long conversationId,
            UserSummary peer,
            Integer disappearAfterSeconds,
            String lastMessage,
            LocalDateTime lastMessageAt
    ) {
    }

    public record ThreadView(
            Long conversationId,
            UserSummary peer,
            Integer disappearAfterSeconds,
            List<MessageView> messages
    ) {
    }

    private final UserRepository userRepository;
    private final ChatConversationRepository conversationRepository;
    private final ChatMessageRepository messageRepository;
    private final StudyResourceRepository resourceRepository;

    public ChatService(
            UserRepository userRepository,
            ChatConversationRepository conversationRepository,
            ChatMessageRepository messageRepository,
            StudyResourceRepository resourceRepository
    ) {
        this.userRepository = userRepository;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.resourceRepository = resourceRepository;
    }

    private User findByEmail(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private User findById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Peer user not found"));
    }

    private static UserSummary toUserSummary(User user) {
        return new UserSummary(user.getId(), user.getName(), user.getEmail(), user.getCampus());
    }

    @Transactional(readOnly = true)
    public List<UserSummary> listUsers(String currentEmail) {
        User me = findByEmail(currentEmail);
        return userRepository.findAll().stream()
                .filter(u -> !u.getId().equals(me.getId()))
                .sorted(Comparator.comparing(User::getName, String.CASE_INSENSITIVE_ORDER))
                .map(ChatService::toUserSummary)
                .toList();
    }

    private ChatConversation getOrCreateConversation(Long a, Long b) {
        if (Objects.equals(a, b)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot chat with yourself");
        }
        long one = Math.min(a, b);
        long two = Math.max(a, b);
        return conversationRepository.findByUserOneIdAndUserTwoId(one, two)
                .orElseGet(() -> {
                    ChatConversation c = new ChatConversation();
                    c.setUserOneId(one);
                    c.setUserTwoId(two);
                    return conversationRepository.save(c);
                });
    }

    @Transactional(readOnly = true)
    public List<ConversationSummary> getConversations(String email) {
        User me = findByEmail(email);
        LocalDateTime now = LocalDateTime.now();

        List<ChatConversation> convs = conversationRepository
                .findByUserOneIdOrUserTwoIdOrderByUpdatedAtDesc(me.getId(), me.getId());

        Set<Long> peerIds = convs.stream()
                .map(c -> c.getUserOneId().equals(me.getId()) ? c.getUserTwoId() : c.getUserOneId())
                .collect(Collectors.toSet());

        Map<Long, User> peers = userRepository.findAllById(peerIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u));

        List<ConversationSummary> result = new ArrayList<>();
        for (ChatConversation conv : convs) {
            Long peerId = conv.getUserOneId().equals(me.getId()) ? conv.getUserTwoId() : conv.getUserOneId();
            User peer = peers.get(peerId);
            if (peer == null) continue;

            List<ChatMessage> active = messageRepository.findActiveMessages(conv.getId(), now);
            ChatMessage last = active.isEmpty() ? null : active.get(active.size() - 1);

            result.add(new ConversationSummary(
                    conv.getId(),
                    toUserSummary(peer),
                    conv.getDisappearAfterSeconds(),
                    last == null ? null : last.getContent(),
                    last == null ? conv.getUpdatedAt() : last.getCreatedAt()
            ));
        }
        return result;
    }

    @Transactional
    public ThreadView getThread(String email, Long otherUserId) {
        User me = findByEmail(email);
        User peer = findById(otherUserId);
        ChatConversation conv = getOrCreateConversation(me.getId(), peer.getId());

        List<ChatMessage> active = messageRepository.findActiveMessages(conv.getId(), LocalDateTime.now());
        Map<Long, TaggedResourceView> resourceMap = loadTaggedResources(active);

        List<MessageView> views = active.stream()
                .map(m -> toMessageView(m, me, peer, resourceMap))
                .toList();

        return new ThreadView(
                conv.getId(),
                toUserSummary(peer),
                conv.getDisappearAfterSeconds(),
                views
        );
    }

    @Transactional
    public MessageView sendMessage(
            String email,
            Long recipientId,
            String content,
            List<Long> taggedResourceIds
    ) {
        User me = findByEmail(email);
        User peer = findById(recipientId);

        String trimmed = content == null ? "" : content.trim();
        List<Long> cleanIds = taggedResourceIds == null
                ? List.of()
                : taggedResourceIds.stream().filter(Objects::nonNull).distinct().toList();

        if (trimmed.isEmpty() && cleanIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Message cannot be empty");
        }

        ChatConversation conv = getOrCreateConversation(me.getId(), peer.getId());

        ChatMessage msg = new ChatMessage();
        msg.setConversationId(conv.getId());
        msg.setSenderId(me.getId());
        msg.setRecipientId(peer.getId());
        msg.setContent(trimmed.isEmpty() ? "Shared a resource" : trimmed);

        if (!cleanIds.isEmpty()) {
            msg.setTaggedResourceIds(cleanIds.stream().map(String::valueOf).collect(Collectors.joining(",")));
        }

        Integer ttl = conv.getDisappearAfterSeconds();
        if (ttl != null && ttl > 0) {
            msg.setExpiresAt(LocalDateTime.now().plusSeconds(ttl));
        }

        ChatMessage saved = messageRepository.save(msg);
        conv.setUpdatedAt(LocalDateTime.now());
        conversationRepository.save(conv);

        Map<Long, TaggedResourceView> resourceMap = loadTaggedResources(List.of(saved));
        return toMessageView(saved, me, peer, resourceMap);
    }

    @Transactional
    public ConversationSummary setDisappearingTimer(String email, Long otherUserId, Integer seconds) {
        User me = findByEmail(email);
        User peer = findById(otherUserId);
        ChatConversation conv = getOrCreateConversation(me.getId(), peer.getId());

        if (seconds != null && seconds <= 0) {
            conv.setDisappearAfterSeconds(null);
        } else {
            conv.setDisappearAfterSeconds(seconds);
        }
        ChatConversation saved = conversationRepository.save(conv);
        return new ConversationSummary(
                saved.getId(),
                toUserSummary(peer),
                saved.getDisappearAfterSeconds(),
                null,
                saved.getUpdatedAt()
        );
    }

    @Scheduled(fixedDelay = 30000)
    @Transactional
    public void purgeExpiredMessages() {
        messageRepository.deleteExpired(LocalDateTime.now());
    }

    private Map<Long, TaggedResourceView> loadTaggedResources(List<ChatMessage> messages) {
        Set<Long> ids = messages.stream()
                .map(ChatMessage::getTaggedResourceIds)
                .filter(s -> s != null && !s.isBlank())
                .flatMap(s -> Arrays.stream(s.split(",")))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> {
                    try {
                        return Long.parseLong(s);
                    } catch (NumberFormatException e) {
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        if (ids.isEmpty()) {
            return Map.of();
        }

        Map<Long, TaggedResourceView> map = new HashMap<>();
        for (StudyResource r : resourceRepository.findAllById(ids)) {
            map.put(r.getId(), new TaggedResourceView(r.getId(), r.getTitle(), r.getOriginalFilename()));
        }
        return map;
    }

    private MessageView toMessageView(
            ChatMessage m,
            User me,
            User peer,
            Map<Long, TaggedResourceView> resourceMap
    ) {
        boolean mine = m.getSenderId().equals(me.getId());
        String senderName = mine ? me.getName() : peer.getName();

        List<TaggedResourceView> tags = new ArrayList<>();
        if (m.getTaggedResourceIds() != null && !m.getTaggedResourceIds().isBlank()) {
            for (String part : m.getTaggedResourceIds().split(",")) {
                try {
                    Long id = Long.parseLong(part.trim());
                    TaggedResourceView view = resourceMap.get(id);
                    if (view != null) tags.add(view);
                } catch (NumberFormatException ignored) {
                }
            }
        }

        return new MessageView(
                m.getId(),
                m.getSenderId(),
                senderName,
                mine,
                m.getContent(),
                tags,
                m.getCreatedAt(),
                m.getExpiresAt()
        );
    }
}
