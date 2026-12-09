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
import org.springframework.security.crypto.password.PasswordEncoder;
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
            String campus,
            String avatarUrl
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
            LocalDateTime editedAt,
            LocalDateTime expiresAt
    ) {
    }

    public record ConversationSummary(
            Long conversationId,
            UserSummary peer,
            Integer disappearAfterSeconds,
            boolean locked,
            String lastMessage,
            LocalDateTime lastMessageAt
    ) {
    }

    public record ThreadView(
            Long conversationId,
            UserSummary peer,
            Integer disappearAfterSeconds,
            boolean locked,
            List<MessageView> messages
    ) {
    }

    private final UserRepository userRepository;
    private final ChatConversationRepository conversationRepository;
    private final ChatMessageRepository messageRepository;
    private final StudyResourceRepository resourceRepository;
    private final PasswordEncoder passwordEncoder;

    public ChatService(
            UserRepository userRepository,
            ChatConversationRepository conversationRepository,
            ChatMessageRepository messageRepository,
            StudyResourceRepository resourceRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.resourceRepository = resourceRepository;
        this.passwordEncoder = passwordEncoder;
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
        return new UserSummary(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getCampus(),
                UserProfileService.buildAvatarUrl(user)
        );
    }

    private static boolean isLockedForUser(ChatConversation conv, Long userId) {
        if (conv.getUserOneId().equals(userId)) {
            return Boolean.TRUE.equals(conv.getLockedByUserOne());
        }
        return Boolean.TRUE.equals(conv.getLockedByUserTwo());
    }

    private static String lockPinForUser(ChatConversation conv, Long userId) {
        return conv.getUserOneId().equals(userId) ? conv.getLockPinUserOne() : conv.getLockPinUserTwo();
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

            boolean locked = isLockedForUser(conv, me.getId());
            List<ChatMessage> active = messageRepository.findActiveMessages(conv.getId(), now);
            ChatMessage last = active.isEmpty() ? null : active.get(active.size() - 1);

            String preview = locked
                    ? "Locked chat"
                    : (last == null ? null : last.getContent());

            result.add(new ConversationSummary(
                    conv.getId(),
                    toUserSummary(peer),
                    conv.getDisappearAfterSeconds(),
                    locked,
                    preview,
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

        boolean locked = isLockedForUser(conv, me.getId());
        List<ChatMessage> active = messageRepository.findActiveMessages(conv.getId(), LocalDateTime.now());
        Map<Long, TaggedResourceView> resourceMap = loadTaggedResources(active);

        List<MessageView> views = active.stream()
                .map(m -> toMessageView(m, me, peer, resourceMap))
                .toList();

        return new ThreadView(
                conv.getId(),
                toUserSummary(peer),
                conv.getDisappearAfterSeconds(),
                locked,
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
    public MessageView editMessage(String email, Long messageId, String newContent) {
        User me = findByEmail(email);
        ChatMessage msg = messageRepository.findById(messageId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Message not found"));

        if (!msg.getSenderId().equals(me.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only edit your own messages");
        }

        String trimmed = newContent == null ? "" : newContent.trim();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Message cannot be empty");
        }

        msg.setContent(trimmed);
        msg.setEditedAt(LocalDateTime.now());
        ChatMessage saved = messageRepository.save(msg);

        User peer = findById(msg.getRecipientId());
        Map<Long, TaggedResourceView> resourceMap = loadTaggedResources(List.of(saved));
        return toMessageView(saved, me, peer, resourceMap);
    }

    @Transactional
    public void deleteMessage(String email, Long messageId) {
        User me = findByEmail(email);
        ChatMessage msg = messageRepository.findById(messageId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Message not found"));

        if (!msg.getSenderId().equals(me.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only delete your own messages");
        }

        messageRepository.delete(msg);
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
                isLockedForUser(saved, me.getId()),
                null,
                saved.getUpdatedAt()
        );
    }

    @Transactional
    public Map<String, Object> lockChat(String email, Long otherUserId, String pin) {
        User me = findByEmail(email);
        User peer = findById(otherUserId);
        String cleanPin = pin == null ? "" : pin.trim();
        if (cleanPin.length() < 4 || cleanPin.length() > 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chat lock PIN must be 4 to 12 characters");
        }

        ChatConversation conv = getOrCreateConversation(me.getId(), peer.getId());
        String encoded = passwordEncoder.encode(cleanPin);

        if (conv.getUserOneId().equals(me.getId())) {
            conv.setLockedByUserOne(true);
            conv.setLockPinUserOne(encoded);
        } else {
            conv.setLockedByUserTwo(true);
            conv.setLockPinUserTwo(encoded);
        }
        conversationRepository.save(conv);
        return Map.of("locked", true);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> verifyLock(String email, Long otherUserId, String pin) {
        User me = findByEmail(email);
        User peer = findById(otherUserId);
        ChatConversation conv = getOrCreateConversation(me.getId(), peer.getId());

        if (!isLockedForUser(conv, me.getId())) {
            return Map.of("unlocked", true);
        }

        String hash = lockPinForUser(conv, me.getId());
        String attempt = pin == null ? "" : pin.trim();
        if (hash == null || !passwordEncoder.matches(attempt, hash)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Incorrect chat lock PIN");
        }
        return Map.of("unlocked", true);
    }

    @Transactional
    public Map<String, Object> removeLock(String email, Long otherUserId, String pin) {
        User me = findByEmail(email);
        User peer = findById(otherUserId);
        ChatConversation conv = getOrCreateConversation(me.getId(), peer.getId());

        if (isLockedForUser(conv, me.getId())) {
            String hash = lockPinForUser(conv, me.getId());
            String attempt = pin == null ? "" : pin.trim();
            if (hash == null || !passwordEncoder.matches(attempt, hash)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Incorrect chat lock PIN");
            }
        }

        if (conv.getUserOneId().equals(me.getId())) {
            conv.setLockedByUserOne(false);
            conv.setLockPinUserOne(null);
        } else {
            conv.setLockedByUserTwo(false);
            conv.setLockPinUserTwo(null);
        }
        conversationRepository.save(conv);
        return Map.of("locked", false);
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
                m.getEditedAt(),
                m.getExpiresAt()
        );
    }
}
