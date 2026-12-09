package com.brainora.brainora.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.dto.ResourceResponse;
import com.brainora.brainora.entity.Role;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.UserRepository;

@Service
public class AiToolsService {

    private static final long PENDING_TTL_MS = 15 * 60 * 1000L;
    private static final DateTimeFormatter DISPLAY_DT = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy · hh:mm a");

    public record ToolInvocationOutcome(
            Map<String, Object> functionResponse,
            Map<String, Object> pendingAction,
            Map<String, Object> actionResult
    ) {
    }

    private record PendingAction(
            String actionId,
            String userEmail,
            String tool,
            String title,
            String summary,
            String timezone,
            Map<String, Object> payload,
            long createdAtMs
    ) {
    }

    private final ReminderService reminderService;
    private final GroupService groupService;
    private final StudyResourceService resourceService;
    private final UserRepository userRepository;
    private final GroupBannerService bannerService;
    private final AiRateLimiterService rateLimiterService;
    private final Map<String, PendingAction> pendingActions = new ConcurrentHashMap<>();

    public AiToolsService(
            ReminderService reminderService,
            GroupService groupService,
            StudyResourceService resourceService,
            UserRepository userRepository,
            GroupBannerService bannerService,
            AiRateLimiterService rateLimiterService
    ) {
        this.reminderService = reminderService;
        this.groupService = groupService;
        this.resourceService = resourceService;
        this.userRepository = userRepository;
        this.bannerService = bannerService;
        this.rateLimiterService = rateLimiterService;
    }

    public List<Map<String, Object>> geminiToolDeclarations() {
        List<Map<String, Object>> fn = new ArrayList<>();

        fn.add(fnDecl("search_resources",
                "Search study resources uploaded in D-Office by title or filename.",
                Map.of("query", prop("STRING", "Search keywords or resource title")),
                List.of("query")));

        fn.add(fnDecl("list_my_groups",
                "List groups the logged-in user belongs to, including owner flag and banner colors.",
                Map.of("query", prop("STRING", "Optional group name filter")),
                List.of()));

        fn.add(fnDecl("list_reminders",
                "List the logged-in user's reminders.",
                Map.of("query", prop("STRING", "Optional search filter by title")),
                List.of()));

        fn.add(fnDecl("search_users",
                "Find registered D-Office users by name or email before adding them to a group or assigning a task.",
                Map.of("query", prop("STRING", "Name or email fragment")),
                List.of("query")));

        fn.add(fnDecl("create_reminder",
                "Create a reminder for the logged-in user immediately. Default repeatCount is 1 unless the user explicitly asks for repeats.",
                Map.of(
                        "title", prop("STRING", "What to remind about"),
                        "remindAtText", prop("STRING", "Date and time text (ISO datetime or relative phrase like 'tomorrow at 6 pm', '8 pm today')"),
                        "notes", prop("STRING", "Optional extra notes"),
                        "repeatCount", prop("INTEGER", "Number of repeats. MUST be 1 unless user explicitly asks for multiple repeats."),
                        "intervalMinutes", prop("INTEGER", "Minutes between repeats. Default 15 only when repeatCount > 1."),
                        "resourceQueries", arrayProp("Resource names mentioned by the user to attach")
                ),
                List.of("title", "remindAtText")));

        fn.add(fnDecl("update_reminder",
                "Prepare a confirmation card to edit an existing reminder's title, date/time, or repeat count.",
                Map.of(
                        "reminderId", prop("INTEGER", "Exact reminder id if known"),
                        "reminderQuery", prop("STRING", "Title fragment to find the reminder"),
                        "newTitle", prop("STRING", "Updated title if requested"),
                        "newRemindAtText", prop("STRING", "Updated date and time if requested"),
                        "newRepeatCount", prop("INTEGER", "Updated repeat count if requested"),
                        "newIntervalMinutes", prop("INTEGER", "Updated interval minutes if requested")
                ),
                List.of()));

        fn.add(fnDecl("delete_reminder",
                "Prepare a confirmation card to delete/cancel a reminder.",
                Map.of(
                        "reminderId", prop("INTEGER", "Exact reminder id if known"),
                        "reminderQuery", prop("STRING", "Title fragment to match reminder")
                ),
                List.of()));

        fn.add(fnDecl("create_group",
                "Prepare a confirmation card to create a new group/classroom with a unique banner and optionally invite users.",
                Map.of(
                        "name", prop("STRING", "Group name"),
                        "description", prop("STRING", "Optional group description"),
                        "memberNames", arrayProp("Names or emails of registered users to invite"),
                        "privateGroup", prop("BOOLEAN", "Whether the group is marked private"),
                        "bannerColor", prop("STRING", "Optional banner color theme requested (e.g. blue, green, purple, teal, rose, orange)")
                ),
                List.of("name")));

        fn.add(fnDecl("add_members",
                "Prepare a confirmation card to add members to an existing group.",
                Map.of(
                        "groupId", prop("INTEGER", "Exact group id if known"),
                        "groupName", prop("STRING", "Group name"),
                        "memberNames", arrayProp("Names or emails of users to add")
                ),
                List.of("memberNames")));

        fn.add(fnDecl("assign_task",
                "Prepare a confirmation card to assign a task or to-do list in a group. Only allowed for group owner or admin.",
                Map.of(
                        "groupId", prop("INTEGER", "Exact group id if known"),
                        "groupName", prop("STRING", "Target group name"),
                        "taskType", prop("STRING", "ASSIGNMENT or TODO_LIST"),
                        "title", prop("STRING", "Task or assignment title"),
                        "description", prop("STRING", "Optional instructions or description"),
                        "dueAtText", prop("STRING", "Optional due date/time text like 'Friday 5 pm'"),
                        "priority", prop("STRING", "LOW, MEDIUM, or HIGH"),
                        "assigneeNames", arrayProp("Optional member names to assign to; omit or empty means everyone in group"),
                        "todoItems", arrayProp("Checklist labels if taskType is TODO_LIST"),
                        "resourceQueries", arrayProp("Resource titles or filenames to attach")
                ),
                List.of("title")));

        fn.add(fnDecl("post_assignment",
                "Prepare a confirmation card to post an assignment in a group. Alias for assign_task with ASSIGNMENT.",
                Map.of(
                        "groupId", prop("INTEGER", "Exact group id if known"),
                        "groupName", prop("STRING", "Target group name"),
                        "title", prop("STRING", "Assignment title"),
                        "description", prop("STRING", "Optional assignment instructions"),
                        "dueAtText", prop("STRING", "Optional due date/time text like 'Friday 5 pm'"),
                        "priority", prop("STRING", "LOW, MEDIUM, or HIGH"),
                        "assigneeNames", arrayProp("Optional member names; empty means everyone"),
                        "resourceQueries", arrayProp("Resource titles or filenames to attach")
                ),
                List.of("title")));

        fn.add(fnDecl("attach_resources",
                "Prepare a confirmation card to attach existing D-Office resources to a reminder.",
                Map.of(
                        "targetType", prop("STRING", "REMINDER"),
                        "targetId", prop("INTEGER", "Exact target id if known"),
                        "targetQuery", prop("STRING", "Target title fragment"),
                        "resourceQueries", arrayProp("Resource titles or filenames to attach")
                ),
                List.of("resourceQueries")));

        fn.add(fnDecl("delete_group",
                "Prepare a confirmation card to permanently delete a group (group owner only).",
                Map.of(
                        "groupId", prop("INTEGER", "Exact group id if known"),
                        "groupName", prop("STRING", "Group name")
                ),
                List.of()));

        return List.of(Map.of("functionDeclarations", fn));
    }

    public ToolInvocationOutcome invokeTool(
            String userEmail,
            String toolName,
            Map<String, Object> rawArgs,
            List<Long> explicitResourceIds,
            String timezone
    ) {
        cleanupExpiredPending();
        Map<String, Object> args = rawArgs == null ? Map.of() : rawArgs;
        String tz = AiDateTimeParser.resolveZone(timezone).getId();

        return switch (toolName) {
            case "search_resources" -> handleSearchResources(args);
            case "list_my_groups" -> handleListMyGroups(userEmail, args);
            case "list_reminders" -> handleListReminders(userEmail, args);
            case "search_users" -> handleSearchUsers(args);
            case "create_reminder" -> handleCreateReminder(userEmail, args, explicitResourceIds, tz);
            case "update_reminder" -> prepareUpdateReminder(userEmail, args, tz);
            case "delete_reminder" -> prepareDeleteReminder(userEmail, args, tz);
            case "create_group" -> prepareCreateGroup(userEmail, args, tz);
            case "add_members" -> prepareAddMembers(userEmail, args, tz);
            case "assign_task", "post_assignment" -> prepareAssignTask(userEmail, toolName, args, explicitResourceIds, tz);
            case "attach_resources" -> prepareAttachResources(userEmail, args, explicitResourceIds, tz);
            case "delete_group" -> prepareDeleteGroup(userEmail, args, tz);
            default -> new ToolInvocationOutcome(
                    Map.of("error", "Unknown tool: " + toolName),
                    null,
                    null
            );
        };
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> executePendingAction(
            String userEmail,
            String actionId,
            Map<String, Object> edits
    ) {
        rateLimiterService.checkActionLimit(userEmail);
        PendingAction pending = pendingActions.get(actionId);
        if (pending == null || Instant.now().toEpochMilli() - pending.createdAtMs() > PENDING_TTL_MS) {
            pendingActions.remove(actionId);
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "This action request has expired. Please ask again.");
        }
        if (!pending.userEmail().equalsIgnoreCase(userEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot confirm another user's action.");
        }

        Map<String, Object> payload = new LinkedHashMap<>(pending.payload());
        if (edits != null && !edits.isEmpty()) {
            payload.putAll(edits);
        }

        Map<String, Object> result;
        try {
            result = switch (pending.tool()) {
                case "create_group" -> runCreateGroup(userEmail, payload);
                case "add_members" -> runAddMembers(userEmail, payload);
                case "assign_task", "post_assignment" -> runAssignTask(userEmail, payload);
                case "update_reminder" -> runUpdateReminder(userEmail, payload, pending.timezone());
                case "delete_reminder" -> runDeleteReminder(userEmail, payload);
                case "attach_resources" -> runAttachResourcesToReminder(userEmail, payload);
                case "delete_group" -> runDeleteGroup(userEmail, payload);
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported action tool.");
            };
            pendingActions.remove(actionId);
            rateLimiterService.logAction(userEmail, pending.tool(), payload, "SUCCESS");
            return result;
        } catch (RuntimeException ex) {
            rateLimiterService.logAction(userEmail, pending.tool(), payload, "FAILED: " + ex.getMessage());
            throw ex;
        }
    }

    public void cancelPendingAction(String userEmail, String actionId) {
        PendingAction pending = pendingActions.get(actionId);
        if (pending != null && pending.userEmail().equalsIgnoreCase(userEmail)) {
            pendingActions.remove(actionId);
            rateLimiterService.logAction(userEmail, pending.tool(), Map.of("actionId", actionId), "CANCELLED");
        }
    }

    private ToolInvocationOutcome handleSearchResources(Map<String, Object> args) {
        String q = str(args.get("query")).toLowerCase(Locale.ROOT);
        List<ResourceResponse> matches = resourceService.getAllResources().stream()
                .filter(r -> q.isEmpty() || containsIgnoreCase(r.getTitle(), q) || containsIgnoreCase(r.getOriginalFilename(), q))
                .limit(10)
                .toList();
        List<Map<String, Object>> views = matches.stream()
                .<Map<String, Object>>map(r -> Map.of(
                        "id", r.getId(),
                        "title", r.getTitle(),
                        "filename", r.getOriginalFilename(),
                        "uploaderName", r.getUploaderName() == null ? "User" : r.getUploaderName()
                ))
                .toList();
        return new ToolInvocationOutcome(Map.of("resources", views, "count", views.size()), null, null);
    }

    private ToolInvocationOutcome handleListMyGroups(String userEmail, Map<String, Object> args) {
        String q = str(args.get("query")).toLowerCase(Locale.ROOT);
        List<GroupService.GroupSummary> groups = groupService.listMyGroups(userEmail).stream()
                .filter(g -> !(g.privateGroup() && g.locked()))
                .filter(g -> q.isEmpty() || containsIgnoreCase(g.name(), q))
                .toList();
        List<Map<String, Object>> list = groups.stream()
                .map(g -> Map.<String, Object>of(
                        "id", g.id(),
                        "name", g.name(),
                        "owner", g.owner(),
                        "privateGroup", g.privateGroup(),
                        "memberCount", g.memberCount() == null ? 0 : g.memberCount(),
                        "taskCount", g.taskCount() == null ? 0 : g.taskCount(),
                        "inviteCode", g.inviteCode() == null ? "" : g.inviteCode()
                ))
                .toList();
        return new ToolInvocationOutcome(Map.of("groups", list, "count", list.size()), null, null);
    }

    private ToolInvocationOutcome handleListReminders(String userEmail, Map<String, Object> args) {
        String q = str(args.get("query")).toLowerCase(Locale.ROOT);
        List<ReminderService.ReminderView> items = reminderService.list(userEmail).stream()
                .filter(r -> q.isEmpty() || containsIgnoreCase(r.title(), q))
                .toList();
        List<Map<String, Object>> list = items.stream()
                .map(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.id());
                    m.put("title", r.title());
                    m.put("remindAt", AiDateTimeParser.formatUtc(r.remindAt(), r.timezone(), DISPLAY_DT));
                    m.put("repeatCount", r.repeatCount());
                    m.put("intervalMinutes", r.intervalMinutes());
                    m.put("active", r.active());
                    return m;
                })
                .toList();
        return new ToolInvocationOutcome(Map.of("reminders", list, "count", list.size()), null, null);
    }

    private ToolInvocationOutcome handleSearchUsers(Map<String, Object> args) {
        String q = str(args.get("query")).toLowerCase(Locale.ROOT);
        List<Map<String, Object>> users = userRepository.findAll().stream()
                .filter(u -> q.isEmpty() || containsIgnoreCase(u.getName(), q) || containsIgnoreCase(u.getEmail(), q))
                .limit(10)
                .map(u -> Map.<String, Object>of(
                        "id", u.getId(),
                        "name", u.getName(),
                        "email", u.getEmail()
                ))
                .toList();
        return new ToolInvocationOutcome(Map.of("users", users, "count", users.size()), null, null);
    }

    private ToolInvocationOutcome handleCreateReminder(
            String userEmail,
            Map<String, Object> args,
            List<Long> explicitResourceIds,
            String timezone
    ) {
        String title = str(args.get("title"));
        String remindAtText = str(args.get("remindAtText"));
        if (title.isEmpty()) {
            return clarify("What would you like me to remind you about?");
        }
        Optional<LocalDateTime> parsedWhenUtc = AiDateTimeParser.parseDateTimeUtc(remindAtText, timezone);
        if (parsedWhenUtc.isEmpty()) {
            return clarify("What date and time should I set the reminder for?");
        }

        rateLimiterService.checkActionLimit(userEmail);

        int repeatCount = intOrDefault(args.get("repeatCount"), 1);
        repeatCount = Math.max(1, Math.min(repeatCount, 50));
        int intervalMinutes = repeatCount > 1 ? Math.max(1, Math.min(intOrDefault(args.get("intervalMinutes"), 15), 10080)) : 15;

        List<String> resourceQueries = strList(args.get("resourceQueries"));
        ResourceResolution resMatch = resolveResources(explicitResourceIds, resourceQueries);
        if (resMatch.clarifyMessage != null) {
            return clarify(resMatch.clarifyMessage);
        }

        ReminderService.ReminderView created = reminderService.create(
                userEmail,
                title,
                strOrNull(args.get("notes")),
                parsedWhenUtc.get(),
                repeatCount,
                intervalMinutes,
                resMatch.resourceIds,
                timezone
        );
        rateLimiterService.logAction(userEmail, "create_reminder", Map.of("id", created.id(), "title", created.title(), "repeatCount", repeatCount), "SUCCESS");

        String formattedWhen = AiDateTimeParser.formatUtc(created.remindAt(), timezone, DISPLAY_DT);
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("type", "REMINDER_CREATED");
        card.put("title", created.title());
        card.put("summary", "Reminder set for " + formattedWhen
                + (created.repeatCount() > 1 ? " · " + created.repeatCount() + " times every " + created.intervalMinutes() + " min" : " · Single reminder"));
        card.put("link", "/reminders");
        card.put("undoId", created.id());
        card.put("reminder", toReminderMap(created, timezone));

        return new ToolInvocationOutcome(
                Map.of("ok", true, "reminder", card.get("reminder"), "summary", card.get("summary")),
                null,
                card
        );
    }

    private ToolInvocationOutcome prepareUpdateReminder(String userEmail, Map<String, Object> args, String timezone) {
        ReminderResolution match = resolveSingleReminder(userEmail, args);
        if (match.clarifyMessage != null) return clarify(match.clarifyMessage);
        ReminderService.ReminderView existing = match.reminder;

        Instant newWhenInstant = existing.remindAt();
        String newWhenText = str(args.get("newRemindAtText"));
        if (!newWhenText.isEmpty()) {
            Optional<LocalDateTime> parsedUtc = AiDateTimeParser.parseDateTimeUtc(newWhenText, timezone);
            if (parsedUtc.isEmpty()) {
                return clarify("What new date and time should I move \"" + existing.title() + "\" to?");
            }
            newWhenInstant = AiDateTimeParser.toUtcInstant(parsedUtc.get());
        }

        String newTitle = str(args.get("newTitle")).isEmpty() ? existing.title() : str(args.get("newTitle"));
        int newRepeats = args.get("newRepeatCount") != null
                ? Math.max(1, Math.min(intOrDefault(args.get("newRepeatCount"), existing.repeatCount()), 50))
                : existing.repeatCount();
        int newInterval = args.get("newIntervalMinutes") != null
                ? Math.max(1, Math.min(intOrDefault(args.get("newIntervalMinutes"), existing.intervalMinutes()), 10080))
                : existing.intervalMinutes();

        String newWhenDisplay = AiDateTimeParser.formatUtc(newWhenInstant, timezone, DISPLAY_DT);
        String origDisplay = AiDateTimeParser.formatUtc(existing.remindAt(), timezone, DISPLAY_DT);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("reminderId", existing.id());
        payload.put("title", newTitle);
        payload.put("remindAt", newWhenInstant.toString());
        payload.put("repeatCount", newRepeats);
        payload.put("intervalMinutes", newInterval);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("Original", existing.title() + " (" + origDisplay + ")");
        details.put("New Title", newTitle);
        details.put("New Date & Time", newWhenDisplay);
        details.put("Repeats", newRepeats == 1 ? "Once" : newRepeats + " times every " + newInterval + " min");

        return createPendingConfirmation(
                userEmail,
                "update_reminder",
                "Update Reminder",
                "Move or edit \"" + existing.title() + "\" to " + newWhenDisplay,
                timezone,
                payload,
                details,
                List.of()
        );
    }

    private ToolInvocationOutcome prepareDeleteReminder(String userEmail, Map<String, Object> args, String timezone) {
        ReminderResolution match = resolveSingleReminder(userEmail, args);
        if (match.clarifyMessage != null) return clarify(match.clarifyMessage);
        ReminderService.ReminderView existing = match.reminder;

        Map<String, Object> payload = Map.of("reminderId", existing.id(), "title", existing.title());
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("Reminder", existing.title());
        details.put("Scheduled", AiDateTimeParser.formatUtc(existing.remindAt(), timezone, DISPLAY_DT));

        return createPendingConfirmation(
                userEmail,
                "delete_reminder",
                "Delete Reminder",
                "Cancel reminder \"" + existing.title() + "\"",
                timezone,
                payload,
                details,
                List.of()
        );
    }

    private ToolInvocationOutcome prepareCreateGroup(String userEmail, Map<String, Object> args, String timezone) {
        String name = str(args.get("name"));
        if (name.isEmpty()) {
            return clarify("What name should I give the new group?");
        }
        String description = str(args.get("description"));
        boolean privateGroup = boolOrDefault(args.get("privateGroup"), false);
        String bannerColor = str(args.get("bannerColor"));

        UserResolution usersRes = resolveUsers(userRepository.findAll(), strList(args.get("memberNames")), null);
        if (usersRes.clarifyMessage != null) {
            return clarify(usersRes.clarifyMessage);
        }

        GroupBannerService.BannerSpec previewBanner = bannerService.generateSpec(name, bannerColor);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", name);
        payload.put("description", description);
        payload.put("memberIds", usersRes.users.stream().map(User::getId).toList());
        payload.put("memberNames", usersRes.users.stream().map(User::getName).toList());
        payload.put("privateGroup", privateGroup);
        payload.put("bannerColor", bannerColor);
        payload.put("bannerColor1", previewBanner.color1());
        payload.put("bannerColor2", previewBanner.color2());
        payload.put("bannerPattern", previewBanner.pattern());

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("Group Name", name);
        if (!description.isEmpty()) details.put("Description", description);
        details.put("Visibility", privateGroup ? "Private group" : "Standard classroom");
        details.put("Members to Invite", usersRes.users.isEmpty()
                ? "Just you (share join link / QR after)"
                : String.join(", ", usersRes.users.stream().map(User::getName).toList()));

        return createPendingConfirmation(
                userEmail,
                "create_group",
                "Create Group",
                "Create group \"" + name + "\"",
                timezone,
                payload,
                details,
                List.of()
        );
    }

    private ToolInvocationOutcome prepareAddMembers(String userEmail, Map<String, Object> args, String timezone) {
        GroupResolution grpMatch = resolveGroup(userEmail, args);
        if (grpMatch.clarifyMessage != null) return clarify(grpMatch.clarifyMessage);
        GroupService.GroupSummary group = grpMatch.group;

        UserResolution usersRes = resolveUsers(userRepository.findAll(), strList(args.get("memberNames")), null);
        if (usersRes.clarifyMessage != null) return clarify(usersRes.clarifyMessage);
        if (usersRes.users.isEmpty()) {
            return clarify("Which registered users should I add to \"" + group.name() + "\"?");
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("groupId", group.id());
        payload.put("groupName", group.name());
        payload.put("memberIds", usersRes.users.stream().map(User::getId).toList());

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("Group", group.name());
        details.put("Users to Add", String.join(", ", usersRes.users.stream().map(User::getName).toList()));

        return createPendingConfirmation(
                userEmail,
                "add_members",
                "Add Group Members",
                "Add members to \"" + group.name() + "\"",
                timezone,
                payload,
                details,
                List.of()
        );
    }

    private ToolInvocationOutcome prepareAssignTask(
            String userEmail,
            String toolName,
            Map<String, Object> args,
            List<Long> explicitResourceIds,
            String timezone
    ) {
        GroupResolution grpMatch = resolveGroup(userEmail, args);
        if (grpMatch.clarifyMessage != null) return clarify(grpMatch.clarifyMessage);
        GroupService.GroupSummary groupSummary = grpMatch.group;

        User actor = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (!groupSummary.owner() && !Role.ADMIN.equals(actor.getRole())) {
            rateLimiterService.logAction(userEmail, toolName, Map.of("groupId", groupSummary.id()), "DENIED_403");
            return new ToolInvocationOutcome(
                    Map.of("permissionError", "Only the group owner or an admin can assign tasks in \"" + groupSummary.name() + "\"."),
                    null,
                    null
            );
        }

        String title = str(args.get("title"));
        if (title.isEmpty()) {
            return clarify("What title should this task have?");
        }

        String taskType = "post_assignment".equals(toolName)
                ? "ASSIGNMENT"
                : ("TODO_LIST".equalsIgnoreCase(str(args.get("taskType"))) ? "TODO_LIST" : "ASSIGNMENT");
        String description = str(args.get("description"));
        String priority = List.of("LOW", "MEDIUM", "HIGH").contains(str(args.get("priority")).toUpperCase(Locale.ROOT))
                ? str(args.get("priority")).toUpperCase(Locale.ROOT)
                : "MEDIUM";
        List<String> todoItems = strList(args.get("todoItems"));

        String dueAtText = str(args.get("dueAtText"));
        LocalDateTime dueAt = null;
        if (!dueAtText.isEmpty()) {
            Optional<LocalDateTime> parsedDue = AiDateTimeParser.parseDateTime(dueAtText, timezone);
            if (parsedDue.isEmpty()) {
                return clarify("Could you clarify the due date and time for \"" + title + "\"?");
            }
            dueAt = parsedDue.get();
        }

        GroupService.GroupDetail detail = groupService.getGroupDetail(userEmail, groupSummary.id());
        List<Long> memberIds = detail.members().stream().map(GroupService.MemberView::id).toList();
        List<User> groupMemberEntities = memberIds.isEmpty() ? List.of() : userRepository.findAllById(memberIds);

        UserResolution assigneeRes = resolveUsers(groupMemberEntities, strList(args.get("assigneeNames")), groupSummary.name());
        if (assigneeRes.clarifyMessage != null) return clarify(assigneeRes.clarifyMessage);

        ResourceResolution resMatch = resolveResources(explicitResourceIds, strList(args.get("resourceQueries")));
        if (resMatch.clarifyMessage != null) return clarify(resMatch.clarifyMessage);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("groupId", detail.id());
        payload.put("groupName", detail.name());
        payload.put("taskType", taskType);
        payload.put("title", title);
        payload.put("description", description);
        payload.put("priority", priority);
        payload.put("dueAt", dueAt == null ? "" : dueAt.toString());
        payload.put("assigneeIds", assigneeRes.users.stream().map(User::getId).toList());
        payload.put("resourceIds", resMatch.resourceIds);
        payload.put("todoItems", todoItems);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("Group", detail.name());
        details.put("Type", "TODO_LIST".equals(taskType) ? "To-Do List" : "Assignment");
        details.put("Title", title);
        if (!description.isEmpty()) details.put("Description", description);
        details.put("Due Date", dueAt == null ? "No due date" : dueAt.format(DISPLAY_DT));
        details.put("Assignees", assigneeRes.users.isEmpty()
                ? "All members (" + detail.members().size() + ")"
                : String.join(", ", assigneeRes.users.stream().map(User::getName).toList()));
        details.put("Attachments", resMatch.resources.isEmpty()
                ? "None"
                : String.join(", ", resMatch.resources.stream().map(ResourceResponse::getTitle).toList()));

        return createPendingConfirmation(
                userEmail,
                toolName,
                "TODO_LIST".equals(taskType) ? "Confirm To-Do List" : "Confirm Assignment",
                "Post \"" + title + "\" in " + detail.name(),
                timezone,
                payload,
                details,
                resMatch.resources
        );
    }

    private ToolInvocationOutcome prepareAttachResources(
            String userEmail,
            Map<String, Object> args,
            List<Long> explicitResourceIds,
            String timezone
    ) {
        ReminderResolution remMatch = resolveSingleReminder(userEmail, Map.of(
                "reminderId", args.get("targetId") == null ? "" : args.get("targetId"),
                "reminderQuery", str(args.get("targetQuery"))
        ));
        if (remMatch.clarifyMessage != null) return clarify(remMatch.clarifyMessage);
        ReminderService.ReminderView reminder = remMatch.reminder;

        ResourceResolution resMatch = resolveResources(explicitResourceIds, strList(args.get("resourceQueries")));
        if (resMatch.clarifyMessage != null) return clarify(resMatch.clarifyMessage);
        if (resMatch.resourceIds.isEmpty()) {
            return clarify("Which resource should I attach to \"" + reminder.title() + "\"?");
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("reminderId", reminder.id());
        payload.put("title", reminder.title());
        payload.put("resourceIds", resMatch.resourceIds);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("Reminder", reminder.title());
        details.put("Attach Resources", String.join(", ", resMatch.resources.stream().map(ResourceResponse::getTitle).toList()));

        return createPendingConfirmation(
                userEmail,
                "attach_resources",
                "Attach Resources",
                "Attach files to \"" + reminder.title() + "\"",
                timezone,
                payload,
                details,
                resMatch.resources
        );
    }

    private ToolInvocationOutcome prepareDeleteGroup(String userEmail, Map<String, Object> args, String timezone) {
        GroupResolution grpMatch = resolveGroup(userEmail, args);
        if (grpMatch.clarifyMessage != null) return clarify(grpMatch.clarifyMessage);
        GroupService.GroupSummary group = grpMatch.group;

        if (!group.owner()) {
            rateLimiterService.logAction(userEmail, "delete_group", Map.of("groupId", group.id()), "DENIED_403");
            return new ToolInvocationOutcome(
                    Map.of("permissionError", "Only the owner of \"" + group.name() + "\" can delete the group."),
                    null,
                    null
            );
        }

        Map<String, Object> payload = Map.of("groupId", group.id(), "groupName", group.name());
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("Group", group.name());
        details.put("Members Affected", String.valueOf(group.memberCount()));
        details.put("Warning", "Deletes all tasks, checklists, and memberships permanently.");

        return createPendingConfirmation(
                userEmail,
                "delete_group",
                "Delete Group",
                "Permanently delete \"" + group.name() + "\"",
                timezone,
                payload,
                details,
                List.of()
        );
    }

    private Map<String, Object> runCreateGroup(String userEmail, Map<String, Object> payload) {
        String name = str(payload.get("name"));
        String desc = str(payload.get("description"));
        List<Long> memberIds = longList(payload.get("memberIds"));
        boolean privateGroup = boolOrDefault(payload.get("privateGroup"), false);
        String bannerColor = str(payload.get("bannerColor"));

        GroupService.GroupDetail created = groupService.createGroup(userEmail, name, desc, memberIds, privateGroup, bannerColor);
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("type", "GROUP_CREATED");
        card.put("title", created.name());
        card.put("summary", "Group created with " + created.members().size() + " member(s) · Code: " + created.inviteCode());
        card.put("link", "/groups");
        card.put("group", toGroupMap(created));
        return card;
    }

    private Map<String, Object> runAddMembers(String userEmail, Map<String, Object> payload) {
        Long groupId = longVal(payload.get("groupId"));
        List<Long> memberIds = longList(payload.get("memberIds"));
        GroupService.GroupDetail updated = groupService.addMembers(userEmail, groupId, memberIds);
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("type", "GROUP_UPDATED");
        card.put("title", updated.name());
        card.put("summary", "Members added to " + updated.name() + " (" + updated.members().size() + " total)");
        card.put("link", "/groups");
        card.put("group", toGroupMap(updated));
        return card;
    }

    private Map<String, Object> runAssignTask(String userEmail, Map<String, Object> payload) {
        Long groupId = longVal(payload.get("groupId"));
        String taskType = str(payload.get("taskType"));
        String title = str(payload.get("title"));
        String description = str(payload.get("description"));
        String priority = str(payload.get("priority"));
        String dueStr = str(payload.get("dueAt"));
        LocalDateTime dueAt = dueStr.isEmpty() ? null : LocalDateTime.parse(dueStr);
        List<Long> assigneeIds = longList(payload.get("assigneeIds"));
        List<Long> resourceIds = longList(payload.get("resourceIds"));
        List<String> todoItems = strList(payload.get("todoItems"));

        GroupService.GroupDetail updated = groupService.createTask(
                userEmail,
                groupId,
                taskType,
                title,
                description,
                priority,
                dueAt,
                assigneeIds,
                resourceIds,
                todoItems
        );
        GroupService.TaskView latest = updated.tasks().isEmpty() ? null : updated.tasks().get(0);

        Map<String, Object> card = new LinkedHashMap<>();
        card.put("type", "TASK_CREATED");
        card.put("title", title);
        card.put("summary", "Posted in " + updated.name() + (dueAt != null ? " · Due " + dueAt.format(DISPLAY_DT) : ""));
        card.put("link", "/groups");
        card.put("group", toGroupMap(updated));
        if (latest != null) {
            card.put("task", Map.of(
                    "id", latest.id(),
                    "title", latest.title(),
                    "taskType", latest.taskType(),
                    "priority", latest.priority(),
                    "dueAt", latest.dueAt() == null ? "" : latest.dueAt().format(DISPLAY_DT),
                    "attachments", latest.taggedResources()
            ));
        }
        return card;
    }

    private Map<String, Object> runUpdateReminder(String userEmail, Map<String, Object> payload, String timezone) {
        Long id = longVal(payload.get("reminderId"));
        String title = str(payload.get("title"));
        String remindAtRaw = str(payload.get("remindAt"));
        LocalDateTime remindAtUtc = remindAtRaw.isEmpty()
                ? null
                : AiDateTimeParser.parseDateTimeUtc(remindAtRaw, timezone).orElse(null);
        Integer repeatCount = payload.get("repeatCount") == null ? null : intOrDefault(payload.get("repeatCount"), 1);
        Integer intervalMinutes = payload.get("intervalMinutes") == null ? null : intOrDefault(payload.get("intervalMinutes"), 15);

        ReminderService.ReminderView updated = reminderService.update(
                userEmail,
                id,
                title.isEmpty() ? null : title,
                null,
                remindAtUtc,
                repeatCount,
                intervalMinutes,
                null
        );
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("type", "REMINDER_UPDATED");
        card.put("title", updated.title());
        card.put("summary", "Updated for " + AiDateTimeParser.formatUtc(updated.remindAt(), timezone, DISPLAY_DT));
        card.put("link", "/reminders");
        card.put("undoId", updated.id());
        card.put("reminder", toReminderMap(updated, timezone));
        return card;
    }

    private Map<String, Object> runDeleteReminder(String userEmail, Map<String, Object> payload) {
        Long id = longVal(payload.get("reminderId"));
        String title = str(payload.get("title"));
        reminderService.delete(userEmail, id);
        return Map.of(
                "type", "REMINDER_DELETED",
                "title", title.isEmpty() ? "Reminder" : title,
                "summary", "Reminder \"" + title + "\" deleted.",
                "link", "/reminders"
        );
    }

    private Map<String, Object> runAttachResourcesToReminder(String userEmail, Map<String, Object> payload) {
        Long id = longVal(payload.get("reminderId"));
        List<Long> newIds = longList(payload.get("resourceIds"));
        ReminderService.ReminderView current = reminderService.list(userEmail).stream()
                .filter(r -> r.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reminder not found"));
        Set<Long> merged = new LinkedHashSet<>();
        current.taggedResources().forEach(t -> merged.add(t.id()));
        merged.addAll(newIds);
        ReminderService.ReminderView updated = reminderService.update(userEmail, id, null, null, null, null, null, new ArrayList<>(merged));
        return Map.of(
                "type", "REMINDER_UPDATED",
                "title", updated.title(),
                "summary", "Resources attached to \"" + updated.title() + "\".",
                "link", "/reminders",
                "reminder", toReminderMap(updated, updated.timezone())
        );
    }

    private Map<String, Object> runDeleteGroup(String userEmail, Map<String, Object> payload) {
        Long groupId = longVal(payload.get("groupId"));
        String groupName = str(payload.get("groupName"));
        groupService.deleteGroup(userEmail, groupId);
        return Map.of(
                "type", "GROUP_DELETED",
                "title", groupName,
                "summary", "Group \"" + groupName + "\" was deleted.",
                "link", "/groups"
        );
    }

    private ToolInvocationOutcome createPendingConfirmation(
            String userEmail,
            String tool,
            String title,
            String summary,
            String timezone,
            Map<String, Object> payload,
            Map<String, Object> details,
            List<ResourceResponse> previewAttachments
    ) {
        String actionId = UUID.randomUUID().toString();
        PendingAction pending = new PendingAction(
                actionId,
                userEmail,
                tool,
                title,
                summary,
                timezone,
                payload,
                Instant.now().toEpochMilli()
        );
        pendingActions.put(actionId, pending);

        Map<String, Object> confirmationCard = new LinkedHashMap<>();
        confirmationCard.put("actionId", actionId);
        confirmationCard.put("tool", tool);
        confirmationCard.put("title", title);
        confirmationCard.put("summary", summary);
        confirmationCard.put("details", details);
        confirmationCard.put("editablePayload", payload);
        confirmationCard.put("attachments", previewAttachments.stream()
                .<Map<String, Object>>map(r -> Map.of("id", r.getId(), "title", r.getTitle(), "filename", r.getOriginalFilename()))
                .toList());

        return new ToolInvocationOutcome(
                Map.of("awaitingConfirmation", true, "actionId", actionId, "summary", summary),
                confirmationCard,
                null
        );
    }

    private record ResourceResolution(List<Long> resourceIds, List<ResourceResponse> resources, String clarifyMessage) {
    }

    private ResourceResolution resolveResources(List<Long> explicitIds, List<String> queries) {
        List<ResourceResponse> all = resourceService.getAllResources();
        Map<Long, ResourceResponse> byId = new LinkedHashMap<>();
        all.forEach(r -> byId.put(r.getId(), r));

        LinkedHashMap<Long, ResourceResponse> picked = new LinkedHashMap<>();
        if (explicitIds != null) {
            for (Long id : explicitIds) {
                if (id != null && byId.containsKey(id)) {
                    picked.put(id, byId.get(id));
                }
            }
        }
        if (queries != null) {
            for (String rawQ : queries) {
                String q = rawQ == null ? "" : rawQ.replaceFirst("^/", "").trim().toLowerCase(Locale.ROOT);
                if (q.isEmpty()) continue;
                boolean alreadyExplicitlyAttached = picked.values().stream()
                        .anyMatch(r -> q.equalsIgnoreCase(r.getTitle())
                                || q.equalsIgnoreCase(r.getOriginalFilename())
                                || containsIgnoreCase(r.getTitle(), q)
                                || containsIgnoreCase(r.getOriginalFilename(), q));
                if (alreadyExplicitlyAttached) {
                    continue;
                }
                List<ResourceResponse> exact = all.stream()
                        .filter(r -> q.equalsIgnoreCase(r.getTitle()) || q.equalsIgnoreCase(r.getOriginalFilename()))
                        .toList();
                if (exact.size() == 1) {
                    picked.put(exact.get(0).getId(), exact.get(0));
                    continue;
                }
                List<ResourceResponse> partial = all.stream()
                        .filter(r -> containsIgnoreCase(r.getTitle(), q) || containsIgnoreCase(r.getOriginalFilename(), q))
                        .toList();
                if (partial.isEmpty()) {
                    return new ResourceResolution(List.of(), List.of(),
                            "I could not find any uploaded resource matching \"" + rawQ + "\". Please check the resource name or upload it first.");
                }
                if (partial.size() > 1) {
                    String opts = String.join(", ", partial.stream().limit(4).map(ResourceResponse::getTitle).toList());
                    return new ResourceResolution(List.of(), List.of(),
                            "Multiple resources match \"" + rawQ + "\" (" + opts + "). Which one did you mean?");
                }
                picked.put(partial.get(0).getId(), partial.get(0));
            }
        }
        return new ResourceResolution(new ArrayList<>(picked.keySet()), new ArrayList<>(picked.values()), null);
    }

    private record GroupResolution(GroupService.GroupSummary group, String clarifyMessage) {
    }

    private GroupResolution resolveGroup(String userEmail, Map<String, Object> args) {
        List<GroupService.GroupSummary> myGroups = groupService.listMyGroups(userEmail);
        if (myGroups.isEmpty()) {
            return new GroupResolution(null, "You are not a member of any group yet. Create or join one first.");
        }
        Long exactId = args.get("groupId") != null ? longVal(args.get("groupId")) : null;
        if (exactId != null) {
            return myGroups.stream()
                    .filter(g -> g.id().equals(exactId))
                    .findFirst()
                    .map(g -> new GroupResolution(g, null))
                    .orElseGet(() -> new GroupResolution(null, "I could not find that group in your memberships."));
        }
        String q = str(args.get("groupName")).toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            if (myGroups.size() == 1) {
                return new GroupResolution(myGroups.get(0), null);
            }
            String names = String.join(", ", myGroups.stream().limit(5).map(GroupService.GroupSummary::name).toList());
            return new GroupResolution(null, "Which group should I use? Your groups: " + names + ".");
        }
        List<GroupService.GroupSummary> exact = myGroups.stream()
                .filter(g -> g.name().equalsIgnoreCase(q))
                .toList();
        if (exact.size() == 1) return new GroupResolution(exact.get(0), null);

        List<GroupService.GroupSummary> partial = myGroups.stream()
                .filter(g -> containsIgnoreCase(g.name(), q))
                .toList();
        if (partial.isEmpty()) {
            return new GroupResolution(null, "I could not find a group matching \"" + str(args.get("groupName")) + "\".");
        }
        if (partial.size() > 1) {
            String names = String.join(", ", partial.stream().limit(4).map(GroupService.GroupSummary::name).toList());
            return new GroupResolution(null, "Multiple groups match \"" + str(args.get("groupName")) + "\": " + names + ". Which one?");
        }
        return new GroupResolution(partial.get(0), null);
    }

    private record ReminderResolution(ReminderService.ReminderView reminder, String clarifyMessage) {
    }

    private ReminderResolution resolveSingleReminder(String userEmail, Map<String, Object> args) {
        List<ReminderService.ReminderView> items = reminderService.list(userEmail);
        if (items.isEmpty()) {
            return new ReminderResolution(null, "You don't have any reminders right now.");
        }
        Long exactId = args.get("reminderId") != null && !str(args.get("reminderId")).isEmpty()
                ? longVal(args.get("reminderId"))
                : null;
        if (exactId != null) {
            return items.stream()
                    .filter(r -> r.id().equals(exactId))
                    .findFirst()
                    .map(r -> new ReminderResolution(r, null))
                    .orElseGet(() -> new ReminderResolution(null, "I could not find that reminder."));
        }
        String q = str(args.get("reminderQuery")).toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            String list = String.join(", ", items.stream().limit(5).map(ReminderService.ReminderView::title).toList());
            return new ReminderResolution(null, "Which reminder do you mean? Your reminders: " + list + ".");
        }
        List<ReminderService.ReminderView> matches = items.stream()
                .filter(r -> containsIgnoreCase(r.title(), q))
                .toList();
        if (matches.isEmpty()) {
            return new ReminderResolution(null, "I could not find a reminder matching \"" + str(args.get("reminderQuery")) + "\".");
        }
        if (matches.size() > 1) {
            String opts = String.join(", ", matches.stream().limit(4).map(ReminderService.ReminderView::title).toList());
            return new ReminderResolution(null, "Multiple reminders match \"" + str(args.get("reminderQuery")) + "\": " + opts + ". Which one?");
        }
        return new ReminderResolution(matches.get(0), null);
    }

    private record UserResolution(List<User> users, String clarifyMessage) {
    }

    private UserResolution resolveUsers(List<User> pool, List<String> names, String groupContext) {
        if (names == null || names.isEmpty()) {
            return new UserResolution(List.of(), null);
        }
        LinkedHashMap<Long, User> matched = new LinkedHashMap<>();
        for (String raw : names) {
            String q = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
            if (q.isEmpty() || "everyone".equals(q) || "all".equals(q) || "all members".equals(q)) {
                continue;
            }
            List<User> exact = pool.stream()
                    .filter(u -> u.getName().equalsIgnoreCase(q) || u.getEmail().equalsIgnoreCase(q))
                    .toList();
            if (exact.size() == 1) {
                matched.put(exact.get(0).getId(), exact.get(0));
                continue;
            }
            List<User> partial = pool.stream()
                    .filter(u -> containsIgnoreCase(u.getName(), q) || containsIgnoreCase(u.getEmail(), q))
                    .sorted(Comparator.comparing(User::getName, String.CASE_INSENSITIVE_ORDER))
                    .toList();
            if (partial.isEmpty()) {
                String scope = groupContext == null ? "registered users" : "members of " + groupContext;
                return new UserResolution(List.of(), "I could not find any user named \"" + raw + "\" among " + scope + ".");
            }
            if (partial.size() > 1) {
                String opts = String.join(", ", partial.stream().limit(4).map(u -> u.getName() + " (" + u.getEmail() + ")").toList());
                return new UserResolution(List.of(), "Several users match \"" + raw + "\": " + opts + ". Which one did you mean?");
            }
            matched.put(partial.get(0).getId(), partial.get(0));
        }
        return new UserResolution(new ArrayList<>(matched.values()), null);
    }

    private static Map<String, Object> toGroupMap(GroupService.GroupDetail g) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", g.id());
        map.put("name", g.name());
        map.put("description", g.description());
        map.put("inviteCode", g.inviteCode());
        map.put("owner", g.owner());
        map.put("privateGroup", g.privateGroup());
        map.put("bannerSeed", g.bannerSeed());
        map.put("bannerColor1", g.bannerColor1());
        map.put("bannerColor2", g.bannerColor2());
        map.put("bannerPattern", g.bannerPattern());
        map.put("hasCustomBanner", g.hasCustomBanner());
        map.put("memberCount", g.members().size());
        return map;
    }

    private static Map<String, Object> toReminderMap(ReminderService.ReminderView r, String timezone) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", r.id());
        map.put("title", r.title());
        map.put("remindAt", r.remindAt().toString());
        map.put("displayWhen", AiDateTimeParser.formatUtc(r.remindAt(), timezone, DISPLAY_DT));
        map.put("repeatCount", r.repeatCount());
        map.put("intervalMinutes", r.intervalMinutes());
        map.put("taggedResources", r.taggedResources());
        return map;
    }

    private static ToolInvocationOutcome clarify(String message) {
        return new ToolInvocationOutcome(Map.of("needsClarification", message), null, null);
    }

    private void cleanupExpiredPending() {
        long now = Instant.now().toEpochMilli();
        pendingActions.entrySet().removeIf(e -> now - e.getValue().createdAtMs() > PENDING_TTL_MS);
    }

    private static Map<String, Object> fnDecl(
            String name,
            String description,
            Map<String, Object> properties,
            List<String> required
    ) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "OBJECT");
        schema.put("properties", properties);
        if (required != null && !required.isEmpty()) {
            schema.put("required", required);
        }
        return Map.of(
                "name", name,
                "description", description,
                "parameters", schema
        );
    }

    private static Map<String, Object> prop(String type, String description) {
        return Map.of("type", type, "description", description);
    }

    private static Map<String, Object> arrayProp(String description) {
        return Map.of("type", "ARRAY", "items", Map.of("type", "STRING"), "description", description);
    }

    private static boolean containsIgnoreCase(String value, String needleLower) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needleLower);
    }

    private static String str(Object o) {
        return o == null ? "" : o.toString().trim();
    }

    private static String strOrNull(Object o) {
        String s = str(o);
        return s.isEmpty() ? null : s;
    }

    private static int intOrDefault(Object o, int fallback) {
        if (o instanceof Number n) return n.intValue();
        try {
            return o == null ? fallback : Integer.parseInt(o.toString().trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static boolean boolOrDefault(Object o, boolean fallback) {
        if (o instanceof Boolean b) return b;
        if (o == null) return fallback;
        return Boolean.parseBoolean(o.toString().trim());
    }

    private static Long longVal(Object o) {
        if (o instanceof Number n) return n.longValue();
        return Long.parseLong(o.toString().trim());
    }

    private static List<String> strList(Object o) {
        if (!(o instanceof List<?> list)) return List.of();
        List<String> out = new ArrayList<>();
        for (Object item : list) {
            if (item != null && !item.toString().trim().isEmpty()) {
                out.add(item.toString().trim());
            }
        }
        return out;
    }

    private static List<Long> longList(Object o) {
        if (!(o instanceof List<?> list)) return List.of();
        List<Long> out = new ArrayList<>();
        for (Object item : list) {
            if (item == null) continue;
            try {
                out.add(longVal(item));
            } catch (Exception ignored) {
            }
        }
        return out;
    }
}
