package com.brainora.brainora.service;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.GroupBannerData;
import com.brainora.brainora.entity.GroupMember;
import com.brainora.brainora.entity.GroupTask;
import com.brainora.brainora.entity.GroupTaskSubmission;
import com.brainora.brainora.entity.GroupTodoItem;
import com.brainora.brainora.entity.Role;
import com.brainora.brainora.entity.StudyGroup;
import com.brainora.brainora.entity.StudyResource;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.exception.PrivateGroupLockedException;
import com.brainora.brainora.repository.GroupBannerRepository;
import com.brainora.brainora.repository.GroupMemberRepository;
import com.brainora.brainora.repository.GroupTaskRepository;
import com.brainora.brainora.repository.GroupTaskSubmissionRepository;
import com.brainora.brainora.repository.GroupTodoItemRepository;
import com.brainora.brainora.repository.StudyGroupRepository;
import com.brainora.brainora.repository.StudyResourceRepository;
import com.brainora.brainora.repository.UserRepository;
import com.brainora.brainora.security.JwtUtil;

import io.jsonwebtoken.Claims;

@Service
public class GroupService {

    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long GROUP_ACCESS_TTL_MS = 30L * 60L * 1000L; // 30 minutes sliding

    public record MemberView(Long id, String name, String email, String campus, String avatarUrl, LocalDateTime joinedAt) {
    }

    public record TodoItemView(
            Long id,
            String label,
            boolean completed,
            int sortOrder,
            boolean canDelete,
            String refreshedGroupToken
    ) {
    }

    public record TaggedResourceView(Long id, String title, String originalFilename) {
    }

    public record TaskView(
            Long id,
            Long groupId,
            String taskType,
            String title,
            String description,
            String priority,
            LocalDateTime dueAt,
            Long createdById,
            String createdByName,
            String createdByAvatarUrl,
            boolean canDelete,
            List<MemberView> assignees,
            List<TaggedResourceView> taggedResources,
            List<TodoItemView> todoItems,
            boolean completedByMe,
            int completedCount,
            int totalMembers,
            LocalDateTime createdAt
    ) {
    }

    public record GroupSummary(
            Long id,
            String name,
            String description,
            String inviteCode,
            String createdByName,
            boolean owner,
            boolean privateGroup,
            boolean locked,
            String bannerSeed,
            String bannerColor1,
            String bannerColor2,
            String bannerPattern,
            boolean hasCustomBanner,
            long bannerVersion,
            String bannerThumbnailUrl,
            Integer memberCount,
            Integer taskCount,
            LocalDateTime createdAt
    ) {
    }

    public record GroupDetail(
            Long id,
            String name,
            String description,
            String inviteCode,
            Long createdById,
            String createdByName,
            boolean owner,
            boolean privateGroup,
            String bannerSeed,
            String bannerColor1,
            String bannerColor2,
            String bannerPattern,
            boolean hasCustomBanner,
            long bannerVersion,
            String bannerThumbnailUrl,
            String bannerUrl,
            LocalDateTime createdAt,
            List<MemberView> members,
            List<TaskView> tasks,
            String refreshedGroupToken
    ) {
    }

    public record UnlockGroupResult(
            String groupAccessToken,
            long expiresInSeconds,
            GroupDetail group
    ) {
    }

    public record PrivacyToggleResult(
            Long id,
            boolean privateGroup,
            boolean locked,
            GroupDetail group
    ) {
    }

    private final StudyGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final GroupTaskRepository taskRepository;
    private final GroupTodoItemRepository todoRepository;
    private final GroupTaskSubmissionRepository submissionRepository;
    private final UserRepository userRepository;
    private final StudyResourceRepository resourceRepository;
    private final NotificationService notificationService;
    private final GroupBannerRepository bannerRepository;
    private final GroupBannerService bannerService;
    private final JwtUtil jwtUtil;
    private final UserService userService;
    private final ImageOptimizationService imageOptimizationService;
    private final MediaSignatureService mediaSignatureService;

    public GroupService(
            StudyGroupRepository groupRepository,
            GroupMemberRepository memberRepository,
            GroupTaskRepository taskRepository,
            GroupTodoItemRepository todoRepository,
            GroupTaskSubmissionRepository submissionRepository,
            UserRepository userRepository,
            StudyResourceRepository resourceRepository,
            NotificationService notificationService,
            GroupBannerRepository bannerRepository,
            GroupBannerService bannerService,
            JwtUtil jwtUtil,
            UserService userService,
            ImageOptimizationService imageOptimizationService,
            MediaSignatureService mediaSignatureService
    ) {
        this.groupRepository = groupRepository;
        this.memberRepository = memberRepository;
        this.taskRepository = taskRepository;
        this.todoRepository = todoRepository;
        this.submissionRepository = submissionRepository;
        this.userRepository = userRepository;
        this.resourceRepository = resourceRepository;
        this.notificationService = notificationService;
        this.bannerRepository = bannerRepository;
        this.bannerService = bannerService;
        this.jwtUtil = jwtUtil;
        this.userService = userService;
        this.imageOptimizationService = imageOptimizationService;
        this.mediaSignatureService = mediaSignatureService;
    }

    private String resolveBannerThumbUrl(StudyGroup group) {
        if (group.getCustomBannerContentType() == null && group.getCustomBannerThumbUrl() == null) {
            return null;
        }
        if (group.getCustomBannerThumbUrl() != null && !group.getCustomBannerThumbUrl().isBlank()) {
            return group.getCustomBannerThumbUrl();
        }
        return mediaSignatureService.signBannerUrl(group.getId(), "thumb", group.getBannerVersion());
    }

    private String resolveBannerFullUrl(StudyGroup group) {
        if (group.getCustomBannerContentType() == null && group.getCustomBannerFullUrl() == null) {
            return null;
        }
        if (group.getCustomBannerFullUrl() != null && !group.getCustomBannerFullUrl().isBlank()) {
            return group.getCustomBannerFullUrl();
        }
        return mediaSignatureService.signBannerUrl(group.getId(), "full", group.getBannerVersion());
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private StudyGroup findGroup(Long groupId) {
        return groupRepository.findById(groupId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Group not found"));
    }

    private void requireMembership(Long groupId, Long userId) {
        if (!memberRepository.existsByGroupIdAndUserId(groupId, userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not a member of this group");
        }
    }

    private boolean isTokenValidForGroup(User user, StudyGroup group, String rawToken) {
        Claims claims = jwtUtil.parseGroupAccessToken(rawToken);
        if (claims == null) return false;
        String subject = claims.getSubject();
        if (subject == null || !subject.equalsIgnoreCase(user.getEmail())) return false;
        Number gid = claims.get("groupId", Number.class);
        Number lcv = claims.get("lcv", Number.class);
        Number pe = claims.get("pe", Number.class);
        if (gid == null || lcv == null || pe == null) return false;
        return gid.longValue() == group.getId()
                && lcv.longValue() == user.getLoginCodeVersion()
                && pe.longValue() == group.getPrivacyEpoch();
    }

    private String issueAccessToken(User user, StudyGroup group) {
        return jwtUtil.generateGroupAccessToken(
                user.getEmail(),
                group.getId(),
                user.getLoginCodeVersion(),
                group.getPrivacyEpoch(),
                GROUP_ACCESS_TTL_MS
        );
    }

    private String requireUnlockedAccess(User me, StudyGroup group, String groupAccessToken) {
        if (!group.isPrivateGroup()) {
            return null;
        }
        if (!isTokenValidForGroup(me, group, groupAccessToken)) {
            throw new PrivateGroupLockedException(
                    group.getId(),
                    group.getName(),
                    false,
                    null,
                    "This is a private group. Enter your login code to continue."
            );
        }
        return issueAccessToken(me, group);
    }

    private Set<Long> parseUnlockedGroupIds(User me, Map<Long, StudyGroup> groupMap, List<String> tokens) {
        Set<Long> unlocked = new HashSet<>();
        if (tokens == null || tokens.isEmpty()) return unlocked;
        for (String raw : tokens) {
            Claims claims = jwtUtil.parseGroupAccessToken(raw);
            if (claims == null) continue;
            if (!me.getEmail().equalsIgnoreCase(claims.getSubject())) continue;
            Number gid = claims.get("groupId", Number.class);
            Number lcv = claims.get("lcv", Number.class);
            Number pe = claims.get("pe", Number.class);
            if (gid == null || lcv == null || pe == null) continue;
            StudyGroup g = groupMap.get(gid.longValue());
            if (g != null && lcv.longValue() == me.getLoginCodeVersion() && pe.longValue() == g.getPrivacyEpoch()) {
                unlocked.add(g.getId());
            }
        }
        return unlocked;
    }

    private String generateInviteCode() {
        String code;
        do {
            StringBuilder sb = new StringBuilder(8);
            for (int i = 0; i < 8; i++) {
                sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
            }
            code = sb.toString();
        } while (groupRepository.findByInviteCodeIgnoreCase(code).isPresent());
        return code;
    }

    @Transactional(readOnly = true)
    public List<GroupSummary> listMyGroups(String email) {
        return listMyGroups(email, List.of());
    }

    @Transactional(readOnly = true)
    public List<GroupSummary> listMyGroups(String email, List<String> groupAccessTokens) {
        User me = findUser(email);
        List<GroupMember> memberships = memberRepository.findByUserId(me.getId());
        if (memberships.isEmpty()) {
            return List.of();
        }

        List<Long> groupIds = memberships.stream().map(GroupMember::getGroupId).distinct().toList();
        List<StudyGroup> groups = groupRepository.findAllById(groupIds);
        Map<Long, StudyGroup> groupMap = groups.stream().collect(Collectors.toMap(StudyGroup::getId, g -> g));
        Set<Long> unlockedIds = parseUnlockedGroupIds(me, groupMap, groupAccessTokens);

        Map<Long, User> creators = userRepository.findAllById(
                        groups.stream().map(StudyGroup::getCreatedById).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(User::getId, u -> u));

        return groups.stream()
                .sorted(Comparator.comparing(StudyGroup::getCreatedAt).reversed())
                .map(g -> {
                    bannerService.ensureBannerPopulated(g, null);
                    User creator = creators.get(g.getCreatedById());
                    boolean isLocked = g.isPrivateGroup() && !unlockedIds.contains(g.getId());
                    Integer memberCount = isLocked ? null : memberRepository.findByGroupId(g.getId()).size();
                    Integer taskCount = isLocked ? null : taskRepository.findByGroupIdOrderByCreatedAtDesc(g.getId()).size();

                    return new GroupSummary(
                            g.getId(),
                            g.getName(),
                            isLocked ? null : g.getDescription(),
                            isLocked ? null : g.getInviteCode(),
                            isLocked ? null : (creator == null ? "User" : creator.getName()),
                            g.getCreatedById().equals(me.getId()),
                            g.isPrivateGroup(),
                            isLocked,
                            g.getBannerSeed(),
                            g.getBannerColor1(),
                            g.getBannerColor2(),
                            g.getBannerPattern(),
                            g.getCustomBannerContentType() != null,
                            g.getBannerVersion(),
                            resolveBannerThumbUrl(g),
                            memberCount,
                            taskCount,
                            g.getCreatedAt()
                    );
                })
                .toList();
    }

    @Transactional
    public GroupDetail createGroup(String email, String name, String description, List<Long> memberIds) {
        return createGroup(email, name, description, memberIds, false, null);
    }

    @Transactional
    public GroupDetail createGroup(
            String email,
            String name,
            String description,
            List<Long> memberIds,
            boolean privateGroup,
            String bannerColor
    ) {
        User creator = findUser(email);
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Group name is required");
        }

        StudyGroup group = new StudyGroup();
        group.setName(cleanName);
        group.setDescription(description == null || description.isBlank() ? null : description.trim());
        group.setInviteCode(generateInviteCode());
        group.setCreatedById(creator.getId());
        group.setPrivateGroup(privateGroup);
        group.setPrivacyEpoch(1L);
        StudyGroup saved = groupRepository.save(group);

        bannerService.ensureBannerPopulated(saved, bannerColor);
        saved = groupRepository.save(saved);

        addMemberIfMissing(saved.getId(), creator.getId());
        if (memberIds != null) {
            List<Long> cleanIds = memberIds.stream()
                    .filter(Objects::nonNull)
                    .filter(uid -> !uid.equals(creator.getId()))
                    .distinct()
                    .toList();
            Map<Long, User> invitedUsers = userRepository.findAllById(cleanIds).stream()
                    .collect(Collectors.toMap(User::getId, u -> u));

            String groupPath = "/groups?group=" + saved.getId();
            for (Long uid : cleanIds) {
                User target = invitedUsers.get(uid);
                if (target != null && addMemberIfMissing(saved.getId(), uid)) {
                    String msg = saved.isPrivateGroup()
                            ? creator.getName() + " added you to private group \"" + saved.getName() + "\". Enter your login code to open it."
                            : creator.getName() + " added you to group \"" + saved.getName() + "\".";
                    notificationService.notifyGroupUserWithEmail(
                            target,
                            "GROUP_INVITE",
                            msg,
                            null,
                            saved.getId(),
                            creator.getId(),
                            "Added to group: " + saved.getName(),
                            "You were added to a group",
                            "Open Group",
                            groupPath,
                            saved.getBannerColor1(),
                            saved.getBannerColor2()
                    );
                }
            }
        }

        return buildGroupDetail(creator, saved, null);
    }

    private boolean addMemberIfMissing(Long groupId, Long userId) {
        if (memberRepository.existsByGroupIdAndUserId(groupId, userId)) {
            return false;
        }
        GroupMember member = new GroupMember();
        member.setGroupId(groupId);
        member.setUserId(userId);
        memberRepository.save(member);
        return true;
    }

    @Transactional(readOnly = true)
    public UnlockGroupResult unlockGroup(String email, Long groupId, String code) {
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        requireMembership(groupId, me.getId());
        userService.verifyLoginCode(me.getEmail(), code);
        String token = issueAccessToken(me, group);
        GroupDetail detail = buildGroupDetail(me, group, token);
        return new UnlockGroupResult(token, GROUP_ACCESS_TTL_MS / 1000L, detail);
    }

    @Transactional
    public PrivacyToggleResult setGroupPrivacy(String email, Long groupId, boolean privateGroup, String groupAccessToken) {
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        requireMembership(groupId, me.getId());
        if (!group.getCreatedById().equals(me.getId()) && !Role.ADMIN.equals(me.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the group owner can change group privacy.");
        }
        if (group.isPrivateGroup()) {
            requireUnlockedAccess(me, group, groupAccessToken);
        }

        group.setPrivateGroup(privateGroup);
        group.setPrivacyEpoch(group.getPrivacyEpoch() + 1L);
        StudyGroup saved = groupRepository.save(group);

        if (saved.isPrivateGroup()) {
            return new PrivacyToggleResult(saved.getId(), true, true, null);
        }
        return new PrivacyToggleResult(saved.getId(), false, false, buildGroupDetail(me, saved, null));
    }

    @Transactional
    public GroupDetail joinByInviteCode(String email, String inviteCode) {
        return joinByInviteCode(email, inviteCode, null, null);
    }

    @Transactional
    public GroupDetail joinByInviteCode(String email, String inviteCode, String loginCode, String groupAccessToken) {
        User me = findUser(email);
        String cleanInvite = inviteCode == null ? "" : inviteCode.trim();
        StudyGroup group = groupRepository.findByInviteCodeIgnoreCase(cleanInvite)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invalid group invite code"));

        String token = null;
        if (group.isPrivateGroup()) {
            if (loginCode != null && !loginCode.isBlank()) {
                userService.verifyLoginCode(me.getEmail(), loginCode);
                token = issueAccessToken(me, group);
            } else if (isTokenValidForGroup(me, group, groupAccessToken)) {
                token = issueAccessToken(me, group);
            } else {
                throw new PrivateGroupLockedException(
                        group.getId(),
                        group.getName(),
                        true,
                        group.getInviteCode(),
                        "This is a private group. Enter your login code to join."
                );
            }
        }

        boolean joined = addMemberIfMissing(group.getId(), me.getId());
        if (joined && !group.getCreatedById().equals(me.getId())) {
            userRepository.findById(group.getCreatedById()).ifPresent(owner -> {
                String msg = me.getName() + " joined your group \"" + group.getName() + "\" via invite link.";
                notificationService.notifyGroupUserWithEmail(
                        owner,
                        "GROUP_INVITE",
                        msg,
                        null,
                        group.getId(),
                        me.getId(),
                        "New member joined " + group.getName(),
                        "New Group Member",
                        "View Group",
                        "/groups?group=" + group.getId(),
                        group.getBannerColor1(),
                        group.getBannerColor2()
                );
            });
        }
        return buildGroupDetail(me, group, token);
    }

    @Transactional
    public GroupDetail addMembers(String email, Long groupId, List<Long> userIds) {
        return addMembers(email, groupId, userIds, null);
    }

    @Transactional
    public GroupDetail addMembers(String email, Long groupId, List<Long> userIds, String groupAccessToken) {
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        requireMembership(groupId, me.getId());
        if (!group.getCreatedById().equals(me.getId()) && !Role.ADMIN.equals(me.getRole())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only the group owner or an admin can add members to this group."
            );
        }
        String refreshedToken = requireUnlockedAccess(me, group, groupAccessToken);

        if (userIds != null) {
            List<Long> cleanIds = userIds.stream()
                    .filter(Objects::nonNull)
                    .filter(uid -> !uid.equals(me.getId()))
                    .distinct()
                    .toList();
            Map<Long, User> invitedUsers = userRepository.findAllById(cleanIds).stream()
                    .collect(Collectors.toMap(User::getId, u -> u));

            String groupPath = "/groups?group=" + group.getId();
            for (Long uid : cleanIds) {
                User target = invitedUsers.get(uid);
                if (target != null && addMemberIfMissing(groupId, uid)) {
                    String msg = group.isPrivateGroup()
                            ? me.getName() + " added you to private group \"" + group.getName() + "\". Enter your login code to open it."
                            : me.getName() + " added you to group \"" + group.getName() + "\".";
                    notificationService.notifyGroupUserWithEmail(
                            target,
                            "GROUP_INVITE",
                            msg,
                            null,
                            group.getId(),
                            me.getId(),
                            "Added to group: " + group.getName(),
                            "You were added to a group",
                            "Open Group",
                            groupPath,
                            group.getBannerColor1(),
                            group.getBannerColor2()
                    );
                }
            }
        }
        return buildGroupDetail(me, group, refreshedToken);
    }

    @Transactional
    public void leaveGroup(String email, Long groupId) {
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        requireMembership(groupId, me.getId());

        if (group.getCreatedById().equals(me.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Group owners cannot leave their own group. Delete the group instead."
            );
        }

        memberRepository.deleteByGroupIdAndUserId(groupId, me.getId());
    }

    @Transactional
    public void deleteGroup(String email, Long groupId) {
        deleteGroup(email, groupId, null);
    }

    @Transactional
    public void deleteGroup(String email, Long groupId, String groupAccessToken) {
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        requireMembership(groupId, me.getId());

        if (!group.getCreatedById().equals(me.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only the group creator can delete this group."
            );
        }
        requireUnlockedAccess(me, group, groupAccessToken);

        List<GroupMember> members = memberRepository.findByGroupId(groupId);
        Set<Long> notifyUserIds = members.stream()
                .map(GroupMember::getUserId)
                .filter(uid -> !uid.equals(me.getId()))
                .collect(Collectors.toSet());
        Map<Long, User> users = notifyUserIds.isEmpty()
                ? Map.of()
                : userRepository.findAllById(notifyUserIds).stream()
                        .collect(Collectors.toMap(User::getId, u -> u));

        List<GroupTask> tasks = taskRepository.findByGroupIdOrderByCreatedAtDesc(groupId);
        for (GroupTask t : tasks) {
            todoRepository.deleteByTaskId(t.getId());
            submissionRepository.deleteByTaskId(t.getId());
        }
        taskRepository.deleteByGroupId(groupId);
        memberRepository.deleteByGroupId(groupId);
        bannerRepository.deleteById(groupId);
        groupRepository.delete(group);

        for (User recipient : users.values()) {
            String msg = me.getName() + " deleted the group \"" + group.getName() + "\".";
            notificationService.notifyGroupUserWithEmail(
                    recipient,
                    "GROUP_TASK",
                    msg,
                    null,
                    null,
                    me.getId(),
                    "Group deleted: " + group.getName(),
                    "Group Deleted",
                    "View Groups",
                    "/groups",
                    group.getBannerColor1(),
                    group.getBannerColor2()
            );
        }
    }

    @Transactional(readOnly = true)
    public GroupDetail getGroupDetail(String email, Long groupId) {
        return getGroupDetail(email, groupId, null);
    }

    @Transactional(readOnly = true)
    public GroupDetail getGroupDetail(String email, Long groupId, String groupAccessToken) {
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        requireMembership(groupId, me.getId());
        String refreshedToken = requireUnlockedAccess(me, group, groupAccessToken);
        return buildGroupDetail(me, group, refreshedToken);
    }

    private GroupDetail buildGroupDetail(User me, StudyGroup group, String refreshedToken) {
        Long groupId = group.getId();
        List<GroupMember> memberRows = memberRepository.findByGroupId(groupId);
        Map<Long, User> userMap = userRepository.findAllById(
                        memberRows.stream().map(GroupMember::getUserId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(User::getId, u -> u));

        List<MemberView> members = memberRows.stream()
                .map(m -> {
                    User u = userMap.get(m.getUserId());
                    if (u == null) return null;
                    return new MemberView(u.getId(), u.getName(), u.getEmail(), u.getCampus(), UserProfileService.buildAvatarUrl(u), m.getJoinedAt());
                })
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(MemberView::name, String.CASE_INSENSITIVE_ORDER))
                .toList();

        List<GroupTask> tasks = taskRepository.findByGroupIdOrderByCreatedAtDesc(groupId);
        List<Long> taskIds = tasks.stream().map(GroupTask::getId).toList();

        Map<Long, List<GroupTodoItem>> todosByTask = taskIds.isEmpty()
                ? Map.of()
                : todoRepository.findByTaskIdInOrderBySortOrderAscIdAsc(taskIds)
                        .stream().collect(Collectors.groupingBy(GroupTodoItem::getTaskId));

        Map<Long, List<GroupTaskSubmission>> subsByTask = taskIds.isEmpty()
                ? Map.of()
                : submissionRepository.findByTaskIdIn(taskIds)
                        .stream().collect(Collectors.groupingBy(GroupTaskSubmission::getTaskId));

        Map<Long, TaggedResourceView> resourceMap = loadTaggedResources(tasks);

        Set<Long> creatorIds = tasks.stream().map(GroupTask::getCreatedById).collect(Collectors.toSet());
        creatorIds.add(group.getCreatedById());
        Map<Long, User> allCreators = new HashMap<>(userMap);
        userRepository.findAllById(creatorIds).forEach(u -> allCreators.put(u.getId(), u));

        Map<Long, MemberView> memberById = members.stream()
                .collect(Collectors.toMap(MemberView::id, m -> m, (a, b) -> a));

        List<TaskView> taskViews = tasks.stream().map(task -> {
            User author = allCreators.get(task.getCreatedById());
            boolean canDelete = task.getCreatedById().equals(me.getId())
                    || group.getCreatedById().equals(me.getId());

            List<TodoItemView> todoViews = todosByTask.getOrDefault(task.getId(), List.of())
                    .stream()
                    .map(t -> new TodoItemView(t.getId(), t.getLabel(), t.isCompleted(), t.getSortOrder(), canDelete, null))
                    .toList();

            List<GroupTaskSubmission> subs = subsByTask.getOrDefault(task.getId(), List.of());
            boolean completedByMe = subs.stream()
                    .anyMatch(s -> s.getUserId().equals(me.getId()) && s.isCompleted());
            int completedCount = (int) subs.stream().filter(GroupTaskSubmission::isCompleted).count();

            List<MemberView> assignees = parseIds(task.getAssigneeIds()).stream()
                    .map(memberById::get)
                    .filter(Objects::nonNull)
                    .toList();

            List<TaggedResourceView> tagged = parseIds(task.getTaggedResourceIds()).stream()
                    .map(resourceMap::get)
                    .filter(Objects::nonNull)
                    .toList();

            return new TaskView(
                    task.getId(),
                    group.getId(),
                    task.getTaskType(),
                    task.getTitle(),
                    task.getDescription(),
                    task.getPriority(),
                    task.getDueAt(),
                    task.getCreatedById(),
                    author == null ? "Member" : author.getName(),
                    UserProfileService.buildAvatarUrl(author),
                    canDelete,
                    assignees,
                    tagged,
                    todoViews,
                    completedByMe,
                    completedCount,
                    members.size(),
                    task.getCreatedAt()
            );
        }).toList();

        User groupCreator = allCreators.get(group.getCreatedById());
        bannerService.ensureBannerPopulated(group, null);
        return new GroupDetail(
                group.getId(),
                group.getName(),
                group.getDescription(),
                group.getInviteCode(),
                group.getCreatedById(),
                groupCreator == null ? "Member" : groupCreator.getName(),
                group.getCreatedById().equals(me.getId()),
                group.isPrivateGroup(),
                group.getBannerSeed(),
                group.getBannerColor1(),
                group.getBannerColor2(),
                group.getBannerPattern(),
                group.getCustomBannerContentType() != null,
                group.getBannerVersion(),
                resolveBannerThumbUrl(group),
                resolveBannerFullUrl(group),
                group.getCreatedAt(),
                members,
                taskViews,
                refreshedToken
        );
    }

    @Transactional
    public GroupDetail uploadBanner(String email, Long groupId, MultipartFile file) {
        return uploadBanner(email, groupId, file, null, null);
    }

    @Transactional
    public GroupDetail uploadBanner(String email, Long groupId, MultipartFile file, String groupAccessToken) {
        return uploadBanner(email, groupId, file, null, groupAccessToken);
    }

    @Transactional
    public GroupDetail uploadBanner(
            String email,
            Long groupId,
            MultipartFile file,
            MultipartFile thumbFile,
            String groupAccessToken
    ) {
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        requireMembership(groupId, me.getId());
        if (!group.getCreatedById().equals(me.getId()) && !Role.ADMIN.equals(me.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the group owner can upload a custom banner.");
        }
        String refreshedToken = requireUnlockedAccess(me, group, groupAccessToken);

        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Please select an image file.");
        }
        if (file.getSize() > ImageOptimizationService.MAX_UPLOAD_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Banner image must not exceed 5 MB.");
        }

        try {
            byte[] mainBytes = file.getBytes();
            byte[] thumbBytes = (thumbFile != null && !thumbFile.isEmpty()) ? thumbFile.getBytes() : null;
            ImageOptimizationService.ProcessedBanner processed =
                    imageOptimizationService.processBanner(groupId, mainBytes, thumbBytes);

            long nextVersion = group.getBannerVersion() + 1L;
            bannerRepository.save(new GroupBannerData(
                    groupId,
                    processed.fullContentType(),
                    processed.fullBytes(),
                    processed.thumbContentType(),
                    processed.thumbBytes(),
                    nextVersion
            ));
            group.setCustomBannerContentType(processed.fullContentType());
            group.setBannerVersion(nextVersion);
            group.setCustomBannerFullUrl(processed.cloudFullUrl());
            group.setCustomBannerThumbUrl(processed.cloudThumbUrl());
            groupRepository.save(group);
            return buildGroupDetail(me, group, refreshedToken);
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Unable to store banner image.", ex);
        }
    }

    @Transactional
    public GroupDetail resetBanner(String email, Long groupId) {
        return resetBanner(email, groupId, null);
    }

    @Transactional
    public GroupDetail resetBanner(String email, Long groupId, String groupAccessToken) {
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        requireMembership(groupId, me.getId());
        if (!group.getCreatedById().equals(me.getId()) && !Role.ADMIN.equals(me.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the group owner can reset the group banner.");
        }
        String refreshedToken = requireUnlockedAccess(me, group, groupAccessToken);
        bannerRepository.deleteById(groupId);
        group.setCustomBannerContentType(null);
        group.setCustomBannerFullUrl(null);
        group.setCustomBannerThumbUrl(null);
        group.setBannerVersion(group.getBannerVersion() + 1L);
        groupRepository.save(group);
        return buildGroupDetail(me, group, refreshedToken);
    }

    @Transactional(readOnly = true)
    public GroupBannerData getBannerData(String email, Long groupId) {
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        requireMembership(group.getId(), me.getId());
        return bannerRepository.findById(groupId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No custom banner uploaded."));
    }

    private static boolean isValidImageSignature(byte[] b, String ext) {
        if (b == null || b.length < 12) return false;
        return switch (ext) {
            case "png" -> (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
            case "webp" -> b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                    && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
            default -> (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
        };
    }

    @Transactional
    public GroupDetail createTask(
            String email,
            Long groupId,
            String taskType,
            String title,
            String description,
            String priority,
            LocalDateTime dueAt,
            List<Long> assigneeIds,
            List<Long> taggedResourceIds,
            List<String> todoItems
    ) {
        return createTask(email, groupId, taskType, title, description, priority, dueAt, assigneeIds, taggedResourceIds, todoItems, null);
    }

    @Transactional
    public GroupDetail createTask(
            String email,
            Long groupId,
            String taskType,
            String title,
            String description,
            String priority,
            LocalDateTime dueAt,
            List<Long> assigneeIds,
            List<Long> taggedResourceIds,
            List<String> todoItems,
            String groupAccessToken
    ) {
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        requireMembership(groupId, me.getId());
        if (!group.getCreatedById().equals(me.getId()) && !Role.ADMIN.equals(me.getRole())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only the group owner or an admin can assign tasks or post assignments in this group."
            );
        }
        String refreshedToken = requireUnlockedAccess(me, group, groupAccessToken);

        String cleanTitle = title == null ? "" : title.trim();
        if (cleanTitle.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Task title is required");
        }

        String resolvedType = "TODO_LIST".equalsIgnoreCase(taskType) ? "TODO_LIST" : "ASSIGNMENT";
        String resolvedPriority = List.of("LOW", "MEDIUM", "HIGH")
                .contains(priority == null ? "" : priority.toUpperCase())
                ? priority.toUpperCase()
                : "MEDIUM";

        List<Long> cleanAssignees = assigneeIds == null
                ? List.of()
                : assigneeIds.stream().filter(Objects::nonNull).distinct().toList();
        List<Long> cleanResources = taggedResourceIds == null
                ? List.of()
                : taggedResourceIds.stream().filter(Objects::nonNull).distinct().toList();

        GroupTask task = new GroupTask();
        task.setGroupId(groupId);
        task.setCreatedById(me.getId());
        task.setTaskType(resolvedType);
        task.setTitle(cleanTitle);
        task.setDescription(description == null || description.isBlank() ? null : description.trim());
        task.setPriority(resolvedPriority);
        task.setDueAt(dueAt);

        if (!cleanAssignees.isEmpty()) {
            task.setAssigneeIds(cleanAssignees.stream().map(String::valueOf).collect(Collectors.joining(",")));
        }

        if (!cleanResources.isEmpty()) {
            task.setTaggedResourceIds(cleanResources.stream().map(String::valueOf).collect(Collectors.joining(",")));
        }

        GroupTask saved = taskRepository.save(task);

        if ("TODO_LIST".equals(resolvedType) && todoItems != null) {
            int order = 0;
            for (String label : todoItems) {
                if (label != null && !label.trim().isEmpty()) {
                    GroupTodoItem item = new GroupTodoItem();
                    item.setTaskId(saved.getId());
                    item.setLabel(label.trim());
                    item.setCompleted(false);
                    item.setSortOrder(order++);
                    todoRepository.save(item);
                }
            }
        }

        Set<Long> assigneeSet = new HashSet<>(cleanAssignees);
        List<GroupMember> members = memberRepository.findByGroupId(groupId);
        Set<Long> recipientIds = members.stream()
                .map(GroupMember::getUserId)
                .filter(uid -> !uid.equals(me.getId()))
                .collect(Collectors.toSet());

        if (!recipientIds.isEmpty()) {
            Map<Long, User> recipients = userRepository.findAllById(recipientIds).stream()
                    .collect(Collectors.toMap(User::getId, u -> u));
            String kindLabel = "TODO_LIST".equals(resolvedType) ? "to-do list" : "assignment";
            String resourceSuffix = cleanResources.isEmpty() ? "" : " (with attached resource)";
            String groupPath = "/groups?group=" + group.getId();

            for (User recipient : recipients.values()) {
                boolean isAssigned = assigneeSet.contains(recipient.getId());
                String msg;
                String subject;
                String heading;

                if (group.isPrivateGroup()) {
                    msg = me.getName() + " posted new activity in private group \"" + group.getName()
                            + "\". Open D-Office and unlock the group to view it.";
                    subject = "New activity in private group: " + group.getName();
                    heading = "Private Group Activity";
                } else {
                    msg = isAssigned
                            ? me.getName() + " assigned you a " + kindLabel + " \"" + saved.getTitle() + "\" in " + group.getName() + resourceSuffix + "."
                            : me.getName() + " posted a new " + kindLabel + " \"" + saved.getTitle() + "\" in " + group.getName() + resourceSuffix + ".";
                    subject = isAssigned
                            ? "Assigned in " + group.getName() + ": " + saved.getTitle()
                            : "New activity in " + group.getName() + ": " + saved.getTitle();
                    heading = isAssigned ? "New Task Assigned to You" : "New Group Activity";
                }

                notificationService.notifyGroupUserWithEmail(
                        recipient,
                        "GROUP_TASK",
                        msg,
                        group.isPrivateGroup() || cleanResources.isEmpty() ? null : cleanResources.get(0),
                        group.getId(),
                        me.getId(),
                        subject,
                        heading,
                        "Open Group",
                        groupPath,
                        group.getBannerColor1(),
                        group.getBannerColor2()
                );
            }
        }

        return buildGroupDetail(me, group, refreshedToken);
    }

    @Transactional
    public TodoItemView toggleTodoItem(String email, Long itemId, String groupAccessToken) {
        User me = findUser(email);
        GroupTodoItem item = todoRepository.findById(itemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "To-do item not found"));
        GroupTask task = taskRepository.findById(item.getTaskId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found"));
        StudyGroup group = findGroup(task.getGroupId());
        requireMembership(group.getId(), me.getId());
        String refreshedToken = requireUnlockedAccess(me, group, groupAccessToken);

        item.setCompleted(!item.isCompleted());
        GroupTodoItem saved = todoRepository.save(item);
        boolean canDelete = task.getCreatedById().equals(me.getId()) || group.getCreatedById().equals(me.getId());
        return new TodoItemView(saved.getId(), saved.getLabel(), saved.isCompleted(), saved.getSortOrder(), canDelete, refreshedToken);
    }

    @Transactional
    public TodoItemView addTodoItem(String email, Long taskId, String label, String groupAccessToken) {
        User me = findUser(email);
        GroupTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found"));
        StudyGroup group = findGroup(task.getGroupId());
        requireMembership(group.getId(), me.getId());
        String refreshedToken = requireUnlockedAccess(me, group, groupAccessToken);

        String clean = label == null ? "" : label.trim();
        if (clean.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Checklist item cannot be empty");
        }

        List<GroupTodoItem> existing = todoRepository.findByTaskIdInOrderBySortOrderAscIdAsc(List.of(taskId));
        GroupTodoItem item = new GroupTodoItem();
        item.setTaskId(taskId);
        item.setLabel(clean);
        item.setCompleted(false);
        item.setSortOrder(existing.size());
        GroupTodoItem saved = todoRepository.save(item);
        boolean canDelete = task.getCreatedById().equals(me.getId()) || group.getCreatedById().equals(me.getId());
        return new TodoItemView(saved.getId(), saved.getLabel(), saved.isCompleted(), saved.getSortOrder(), canDelete, refreshedToken);
    }

    @Transactional
    public String deleteTodoItem(String email, Long itemId, String groupAccessToken) {
        User me = findUser(email);
        GroupTodoItem item = todoRepository.findById(itemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "To-do item not found"));
        GroupTask task = taskRepository.findById(item.getTaskId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found"));
        StudyGroup group = findGroup(task.getGroupId());
        requireMembership(group.getId(), me.getId());
        if (!task.getCreatedById().equals(me.getId()) && !group.getCreatedById().equals(me.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not have permission to delete this to-do item");
        }
        String refreshedToken = requireUnlockedAccess(me, group, groupAccessToken);

        todoRepository.delete(item);
        return refreshedToken;
    }

    @Transactional
    public Map<String, Object> toggleTaskCompletion(String email, Long taskId, String groupAccessToken) {
        User me = findUser(email);
        GroupTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found"));
        StudyGroup group = findGroup(task.getGroupId());
        requireMembership(task.getGroupId(), me.getId());
        String refreshedToken = requireUnlockedAccess(me, group, groupAccessToken);

        GroupTaskSubmission sub = submissionRepository.findByTaskIdAndUserId(taskId, me.getId())
                .orElseGet(() -> {
                    GroupTaskSubmission created = new GroupTaskSubmission();
                    created.setTaskId(taskId);
                    created.setUserId(me.getId());
                    created.setCompleted(false);
                    return created;
                });

        sub.setCompleted(!sub.isCompleted());
        submissionRepository.save(sub);

        Map<String, Object> res = new HashMap<>();
        res.put("taskId", taskId);
        res.put("completed", sub.isCompleted());
        if (refreshedToken != null) res.put("refreshedGroupToken", refreshedToken);
        return res;
    }

    @Transactional
    public String deleteTask(String email, Long taskId, String groupAccessToken) {
        User me = findUser(email);
        GroupTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found"));
        StudyGroup group = findGroup(task.getGroupId());
        requireMembership(group.getId(), me.getId());

        if (!task.getCreatedById().equals(me.getId()) && !group.getCreatedById().equals(me.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot delete this task");
        }
        String refreshedToken = requireUnlockedAccess(me, group, groupAccessToken);

        List<Long> assignees = parseIds(task.getAssigneeIds());
        Set<Long> notifyIds = assignees.isEmpty()
                ? memberRepository.findByGroupId(group.getId()).stream()
                        .map(GroupMember::getUserId)
                        .filter(uid -> !uid.equals(me.getId()))
                        .collect(Collectors.toSet())
                : assignees.stream().filter(uid -> !uid.equals(me.getId())).collect(Collectors.toSet());

        Map<Long, User> recipients = notifyIds.isEmpty()
                ? Map.of()
                : userRepository.findAllById(notifyIds).stream()
                        .collect(Collectors.toMap(User::getId, u -> u));

        todoRepository.deleteByTaskId(taskId);
        submissionRepository.deleteByTaskId(taskId);
        taskRepository.delete(task);

        String groupPath = "/groups?group=" + group.getId();
        for (User recipient : recipients.values()) {
            String msg = group.isPrivateGroup()
                    ? me.getName() + " updated tasks in private group \"" + group.getName() + "\"."
                    : me.getName() + " removed \"" + task.getTitle() + "\" in " + group.getName() + ".";
            String subject = group.isPrivateGroup()
                    ? "Activity update in " + group.getName()
                    : "Task removed in " + group.getName();
            notificationService.notifyGroupUserWithEmail(
                    recipient,
                    "GROUP_TASK",
                    msg,
                    null,
                    group.getId(),
                    me.getId(),
                    subject,
                    "Group Activity Update",
                    "View Group",
                    groupPath,
                    group.getBannerColor1(),
                    group.getBannerColor2()
            );
        }
        return refreshedToken;
    }

    private Map<Long, TaggedResourceView> loadTaggedResources(List<GroupTask> tasks) {
        Set<Long> ids = tasks.stream()
                .flatMap(t -> parseIds(t.getTaggedResourceIds()).stream())
                .collect(Collectors.toSet());
        if (ids.isEmpty()) return Map.of();

        Map<Long, TaggedResourceView> map = new HashMap<>();
        for (StudyResource r : resourceRepository.findAllById(ids)) {
            map.put(r.getId(), new TaggedResourceView(r.getId(), r.getTitle(), r.getOriginalFilename()));
        }
        return map;
    }

    private static List<Long> parseIds(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        List<Long> result = new ArrayList<>();
        for (String part : Arrays.asList(csv.split(","))) {
            try {
                long val = Long.parseLong(part.trim());
                result.add(val);
            } catch (NumberFormatException ignored) {
            }
        }
        return result;
    }
}
