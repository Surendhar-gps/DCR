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
import com.brainora.brainora.repository.GroupBannerRepository;
import com.brainora.brainora.repository.GroupMemberRepository;
import com.brainora.brainora.repository.GroupTaskRepository;
import com.brainora.brainora.repository.GroupTaskSubmissionRepository;
import com.brainora.brainora.repository.GroupTodoItemRepository;
import com.brainora.brainora.repository.StudyGroupRepository;
import com.brainora.brainora.repository.StudyResourceRepository;
import com.brainora.brainora.repository.UserRepository;

@Service
public class GroupService {

    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    public record MemberView(Long id, String name, String email, String campus, String avatarUrl, LocalDateTime joinedAt) {
    }

    public record TodoItemView(Long id, String label, boolean completed, int sortOrder, boolean canDelete) {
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
            String bannerSeed,
            String bannerColor1,
            String bannerColor2,
            String bannerPattern,
            boolean hasCustomBanner,
            int memberCount,
            int taskCount,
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
            LocalDateTime createdAt,
            List<MemberView> members,
            List<TaskView> tasks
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
            GroupBannerService bannerService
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
        User me = findUser(email);
        List<GroupMember> memberships = memberRepository.findByUserId(me.getId());
        if (memberships.isEmpty()) {
            return List.of();
        }

        List<Long> groupIds = memberships.stream().map(GroupMember::getGroupId).distinct().toList();
        List<StudyGroup> groups = groupRepository.findAllById(groupIds);
        Map<Long, User> creators = userRepository.findAllById(
                        groups.stream().map(StudyGroup::getCreatedById).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(User::getId, u -> u));

        return groups.stream()
                .sorted(Comparator.comparing(StudyGroup::getCreatedAt).reversed())
                .map(g -> {
                    bannerService.ensureBannerPopulated(g, null);
                    User creator = creators.get(g.getCreatedById());
                    int members = memberRepository.findByGroupId(g.getId()).size();
                    int tasks = taskRepository.findByGroupIdOrderByCreatedAtDesc(g.getId()).size();
                    return new GroupSummary(
                            g.getId(),
                            g.getName(),
                            g.getDescription(),
                            g.getInviteCode(),
                            creator == null ? "User" : creator.getName(),
                            g.getCreatedById().equals(me.getId()),
                            g.isPrivateGroup(),
                            g.getBannerSeed(),
                            g.getBannerColor1(),
                            g.getBannerColor2(),
                            g.getBannerPattern(),
                            g.getCustomBannerContentType() != null,
                            members,
                            tasks,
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

            for (Long uid : cleanIds) {
                User target = invitedUsers.get(uid);
                if (target != null && addMemberIfMissing(saved.getId(), uid)) {
                    String msg = creator.getName() + " added you to group \"" + saved.getName() + "\".";
                    notificationService.notifyUserWithEmail(
                            target,
                            "GROUP_INVITE",
                            msg,
                            null,
                            "Added to group: " + saved.getName(),
                            "You were added to a group",
                            "Open Groups",
                            "/groups",
                            saved.getBannerColor1(),
                            saved.getBannerColor2()
                    );
                }
            }
        }

        return getGroupDetail(email, saved.getId());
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

    @Transactional
    public GroupDetail joinByInviteCode(String email, String inviteCode) {
        User me = findUser(email);
        String code = inviteCode == null ? "" : inviteCode.trim();
        StudyGroup group = groupRepository.findByInviteCodeIgnoreCase(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invalid group invite code"));

        boolean joined = addMemberIfMissing(group.getId(), me.getId());
        if (joined && !group.getCreatedById().equals(me.getId())) {
            userRepository.findById(group.getCreatedById()).ifPresent(owner -> {
                String msg = me.getName() + " joined your group \"" + group.getName() + "\" via invite link.";
                notificationService.notifyUserWithEmail(
                        owner,
                        "GROUP_INVITE",
                        msg,
                        null,
                        "New member joined " + group.getName(),
                        "New Group Member",
                        "View Group",
                        "/groups"
                );
            });
        }
        return getGroupDetail(email, group.getId());
    }

    @Transactional
    public GroupDetail addMembers(String email, Long groupId, List<Long> userIds) {
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        requireMembership(groupId, me.getId());
        if (!group.getCreatedById().equals(me.getId()) && !Role.ADMIN.equals(me.getRole())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only the group owner or an admin can assign tasks or post assignments in this group."
            );
        }

        if (userIds != null) {
            List<Long> cleanIds = userIds.stream()
                    .filter(Objects::nonNull)
                    .filter(uid -> !uid.equals(me.getId()))
                    .distinct()
                    .toList();
            Map<Long, User> invitedUsers = userRepository.findAllById(cleanIds).stream()
                    .collect(Collectors.toMap(User::getId, u -> u));

            for (Long uid : cleanIds) {
                User target = invitedUsers.get(uid);
                if (target != null && addMemberIfMissing(groupId, uid)) {
                    String msg = me.getName() + " added you to group \"" + group.getName() + "\".";
                    notificationService.notifyUserWithEmail(
                            target,
                            "GROUP_INVITE",
                            msg,
                            null,
                            "Added to group: " + group.getName(),
                            "You were added to a group",
                            "Open Groups",
                            "/groups"
                    );
                }
            }
        }
        return getGroupDetail(email, groupId);
    }

    @Transactional
    public void leaveGroup(String email, Long groupId) {
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        requireMembership(groupId, me.getId());
        if (!group.getCreatedById().equals(me.getId()) && !Role.ADMIN.equals(me.getRole())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only the group owner or an admin can assign tasks or post assignments in this group."
            );
        }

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
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);

        if (!group.getCreatedById().equals(me.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only the group creator can delete this group."
            );
        }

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
            notificationService.notifyUserWithEmail(
                    recipient,
                    "GROUP_TASK",
                    msg,
                    null,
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
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        requireMembership(groupId, me.getId());
        if (!group.getCreatedById().equals(me.getId()) && !Role.ADMIN.equals(me.getRole())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only the group owner or an admin can assign tasks or post assignments in this group."
            );
        }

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
                    .map(t -> new TodoItemView(t.getId(), t.getLabel(), t.isCompleted(), t.getSortOrder(), canDelete))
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
                group.getCreatedAt(),
                members,
                taskViews
        );
    }

    @Transactional
    public GroupDetail uploadBanner(String email, Long groupId, MultipartFile file) {
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        if (!group.getCreatedById().equals(me.getId()) && !Role.ADMIN.equals(me.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the group owner can upload a custom banner.");
        }
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Please select an image file.");
        }
        if (file.getSize() > 2L * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Banner image must not exceed 2 MB.");
        }

        String orig = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        String ext = orig.contains(".") ? orig.substring(orig.lastIndexOf('.') + 1) : "";
        if (!Set.of("png", "jpg", "jpeg", "webp").contains(ext)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Banner must be PNG, JPG, or WEBP.");
        }

        try {
            byte[] bytes = file.getBytes();
            if (!isValidImageSignature(bytes, ext)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid image file.");
            }
            String contentType = switch (ext) {
                case "png" -> "image/png";
                case "webp" -> "image/webp";
                default -> "image/jpeg";
            };
            bannerRepository.save(new GroupBannerData(groupId, contentType, bytes));
            group.setCustomBannerContentType(contentType);
            groupRepository.save(group);
            return getGroupDetail(email, groupId);
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Unable to store banner image.", ex);
        }
    }

    @Transactional
    public GroupDetail resetBanner(String email, Long groupId) {
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        if (!group.getCreatedById().equals(me.getId()) && !Role.ADMIN.equals(me.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the group owner can reset the group banner.");
        }
        bannerRepository.deleteById(groupId);
        group.setCustomBannerContentType(null);
        groupRepository.save(group);
        return getGroupDetail(email, groupId);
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
        User me = findUser(email);
        StudyGroup group = findGroup(groupId);
        requireMembership(groupId, me.getId());
        if (!group.getCreatedById().equals(me.getId()) && !Role.ADMIN.equals(me.getRole())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only the group owner or an admin can assign tasks or post assignments in this group."
            );
        }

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

        // Notify group members (never notify the creator about their own action)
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

            for (User recipient : recipients.values()) {
                boolean isAssigned = assigneeSet.contains(recipient.getId());
                String msg = isAssigned
                        ? me.getName() + " assigned you a " + kindLabel + " \"" + saved.getTitle() + "\" in " + group.getName() + resourceSuffix + "."
                        : me.getName() + " posted a new " + kindLabel + " \"" + saved.getTitle() + "\" in " + group.getName() + resourceSuffix + ".";
                String subject = isAssigned
                        ? "Assigned in " + group.getName() + ": " + saved.getTitle()
                        : "New activity in " + group.getName() + ": " + saved.getTitle();
                String heading = isAssigned ? "New Task Assigned to You" : "New Group Activity";

                notificationService.notifyUserWithEmail(
                        recipient,
                        "GROUP_TASK",
                        msg,
                        cleanResources.isEmpty() ? null : cleanResources.get(0),
                        subject,
                        heading,
                        "Open Group",
                        "/groups",
                        group.getBannerColor1(),
                        group.getBannerColor2()
                );
            }
        }

        return getGroupDetail(email, groupId);
    }

    @Transactional
    public TodoItemView toggleTodoItem(String email, Long itemId) {
        User me = findUser(email);
        GroupTodoItem item = todoRepository.findById(itemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "To-do item not found"));
        GroupTask task = taskRepository.findById(item.getTaskId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found"));
        StudyGroup group = findGroup(task.getGroupId());
        requireMembership(group.getId(), me.getId());

        item.setCompleted(!item.isCompleted());
        GroupTodoItem saved = todoRepository.save(item);
        boolean canDelete = task.getCreatedById().equals(me.getId()) || group.getCreatedById().equals(me.getId());
        return new TodoItemView(saved.getId(), saved.getLabel(), saved.isCompleted(), saved.getSortOrder(), canDelete);
    }

    @Transactional
    public TodoItemView addTodoItem(String email, Long taskId, String label) {
        User me = findUser(email);
        GroupTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found"));
        StudyGroup group = findGroup(task.getGroupId());
        requireMembership(group.getId(), me.getId());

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
        return new TodoItemView(saved.getId(), saved.getLabel(), saved.isCompleted(), saved.getSortOrder(), canDelete);
    }

    @Transactional
    public void deleteTodoItem(String email, Long itemId) {
        User me = findUser(email);
        GroupTodoItem item = todoRepository.findById(itemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "To-do item not found"));
        GroupTask task = taskRepository.findById(item.getTaskId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found"));
        StudyGroup group = findGroup(task.getGroupId());

        if (!task.getCreatedById().equals(me.getId()) && !group.getCreatedById().equals(me.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not have permission to delete this to-do item");
        }

        todoRepository.delete(item);
    }

    @Transactional
    public Map<String, Object> toggleTaskCompletion(String email, Long taskId) {
        User me = findUser(email);
        GroupTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found"));
        requireMembership(task.getGroupId(), me.getId());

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

        return Map.of("taskId", taskId, "completed", sub.isCompleted());
    }

    @Transactional
    public void deleteTask(String email, Long taskId) {
        User me = findUser(email);
        GroupTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found"));
        StudyGroup group = findGroup(task.getGroupId());

        if (!task.getCreatedById().equals(me.getId()) && !group.getCreatedById().equals(me.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot delete this task");
        }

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

        for (User recipient : recipients.values()) {
            String msg = me.getName() + " removed \"" + task.getTitle() + "\" in " + group.getName() + ".";
            notificationService.notifyUserWithEmail(
                    recipient,
                    "GROUP_TASK",
                    msg,
                    null,
                    "Task removed in " + group.getName(),
                    "Task Removed",
                    "View Group",
                    "/groups"
            );
        }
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
