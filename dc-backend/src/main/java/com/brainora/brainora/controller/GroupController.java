package com.brainora.brainora.controller;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.brainora.brainora.entity.GroupBannerData;
import com.brainora.brainora.service.GroupService;

@RestController
@RequestMapping("/api/groups")
public class GroupController {

    private static final String HDR_TOKEN = "X-Group-Access-Token";
    private static final String HDR_TOKENS = "X-Group-Access-Tokens";
    private static final String HDR_REFRESHED = "X-Refreshed-Group-Token";

    public record CreateGroupRequest(
            String name,
            String description,
            List<Long> memberIds,
            Boolean privateGroup,
            String bannerColor
    ) {
    }

    public record AddMembersRequest(List<Long> userIds) {
    }

    public record CreateTaskRequest(
            String taskType,
            String title,
            String description,
            String priority,
            LocalDateTime dueAt,
            List<Long> assigneeIds,
            List<Long> taggedResourceIds,
            List<String> todoItems
    ) {
    }

    public record AddTodoItemRequest(String label) {
    }

    public record UnlockGroupRequest(String code) {
    }

    public record PrivacyRequest(Boolean privateGroup) {
    }

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    private static List<String> parseTokensHeader(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static <T> ResponseEntity<T> withRefreshedToken(T body, String token) {
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
        if (token != null && !token.isBlank()) {
            builder.header(HDR_REFRESHED, token);
        }
        return builder.body(body);
    }

    @GetMapping
    public List<GroupService.GroupSummary> listMyGroups(
            @RequestHeader(value = HDR_TOKENS, required = false) String tokensHeader,
            Authentication authentication
    ) {
        return groupService.listMyGroups(authentication.getName(), parseTokensHeader(tokensHeader));
    }

    @PostMapping
    public ResponseEntity<GroupService.GroupDetail> createGroup(
            @RequestBody CreateGroupRequest request,
            Authentication authentication
    ) {
        GroupService.GroupDetail created = groupService.createGroup(
                authentication.getName(),
                request.name(),
                request.description(),
                request.memberIds(),
                Boolean.TRUE.equals(request.privateGroup()),
                request.bannerColor()
        );
        return withRefreshedToken(created, created.refreshedGroupToken());
    }

    @PostMapping("/{id}/unlock")
    public ResponseEntity<GroupService.UnlockGroupResult> unlockGroup(
            @PathVariable Long id,
            @RequestBody UnlockGroupRequest request,
            Authentication authentication
    ) {
        GroupService.UnlockGroupResult res = groupService.unlockGroup(
                authentication.getName(),
                id,
                request != null ? request.code() : ""
        );
        return withRefreshedToken(res, res.groupAccessToken());
    }

    @PatchMapping("/{id}/privacy")
    public GroupService.PrivacyToggleResult setPrivacy(
            @PathVariable Long id,
            @RequestBody PrivacyRequest request,
            @RequestHeader(value = HDR_TOKEN, required = false) String groupToken,
            Authentication authentication
    ) {
        return groupService.setGroupPrivacy(
                authentication.getName(),
                id,
                request != null && Boolean.TRUE.equals(request.privateGroup()),
                groupToken
        );
    }

    @GetMapping("/{id}/banner")
    public ResponseEntity<byte[]> getBanner(
            @PathVariable Long id,
            Authentication authentication
    ) {
        GroupBannerData banner = groupService.getBannerData(authentication.getName(), id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(banner.getContentType()))
                .body(banner.getData());
    }

    @PostMapping(value = "/{id}/banner", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<GroupService.GroupDetail> uploadBanner(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "thumb", required = false) MultipartFile thumb,
            @RequestHeader(value = HDR_TOKEN, required = false) String groupToken,
            Authentication authentication
    ) {
        GroupService.GroupDetail updated = groupService.uploadBanner(authentication.getName(), id, file, thumb, groupToken);
        return withRefreshedToken(updated, updated.refreshedGroupToken());
    }

    @DeleteMapping("/{id}/banner")
    public ResponseEntity<GroupService.GroupDetail> resetBanner(
            @PathVariable Long id,
            @RequestHeader(value = HDR_TOKEN, required = false) String groupToken,
            Authentication authentication
    ) {
        GroupService.GroupDetail updated = groupService.resetBanner(authentication.getName(), id, groupToken);
        return withRefreshedToken(updated, updated.refreshedGroupToken());
    }

    @GetMapping("/{id}")
    public ResponseEntity<GroupService.GroupDetail> getGroup(
            @PathVariable Long id,
            @RequestHeader(value = HDR_TOKEN, required = false) String groupToken,
            Authentication authentication
    ) {
        GroupService.GroupDetail detail = groupService.getGroupDetail(authentication.getName(), id, groupToken);
        return withRefreshedToken(detail, detail.refreshedGroupToken());
    }

    @DeleteMapping("/{id}")
    public void deleteGroup(
            @PathVariable Long id,
            @RequestHeader(value = HDR_TOKEN, required = false) String groupToken,
            Authentication authentication
    ) {
        groupService.deleteGroup(authentication.getName(), id, groupToken);
    }

    @PostMapping("/{id}/leave")
    public void leaveGroup(
            @PathVariable Long id,
            Authentication authentication
    ) {
        groupService.leaveGroup(authentication.getName(), id);
    }

    @PostMapping("/join/{inviteCode}")
    public ResponseEntity<GroupService.GroupDetail> joinByInviteCode(
            @PathVariable String inviteCode,
            @RequestBody(required = false) UnlockGroupRequest request,
            @RequestHeader(value = HDR_TOKEN, required = false) String groupToken,
            Authentication authentication
    ) {
        GroupService.GroupDetail detail = groupService.joinByInviteCode(
                authentication.getName(),
                inviteCode,
                request != null ? request.code() : null,
                groupToken
        );
        return withRefreshedToken(detail, detail.refreshedGroupToken());
    }

    @PostMapping("/{id}/members")
    public ResponseEntity<GroupService.GroupDetail> addMembers(
            @PathVariable Long id,
            @RequestBody AddMembersRequest request,
            @RequestHeader(value = HDR_TOKEN, required = false) String groupToken,
            Authentication authentication
    ) {
        GroupService.GroupDetail updated = groupService.addMembers(authentication.getName(), id, request.userIds(), groupToken);
        return withRefreshedToken(updated, updated.refreshedGroupToken());
    }

    @PostMapping("/{id}/tasks")
    public ResponseEntity<GroupService.GroupDetail> createTask(
            @PathVariable Long id,
            @RequestBody CreateTaskRequest request,
            @RequestHeader(value = HDR_TOKEN, required = false) String groupToken,
            Authentication authentication
    ) {
        GroupService.GroupDetail updated = groupService.createTask(
                authentication.getName(),
                id,
                request.taskType(),
                request.title(),
                request.description(),
                request.priority(),
                request.dueAt(),
                request.assigneeIds(),
                request.taggedResourceIds(),
                request.todoItems(),
                groupToken
        );
        return withRefreshedToken(updated, updated.refreshedGroupToken());
    }

    @PostMapping("/todos/{itemId}/toggle")
    public ResponseEntity<GroupService.TodoItemView> toggleTodo(
            @PathVariable Long itemId,
            @RequestHeader(value = HDR_TOKEN, required = false) String groupToken,
            Authentication authentication
    ) {
        GroupService.TodoItemView view = groupService.toggleTodoItem(authentication.getName(), itemId, groupToken);
        return withRefreshedToken(view, view.refreshedGroupToken());
    }

    @PostMapping("/tasks/{taskId}/todos")
    public ResponseEntity<GroupService.TodoItemView> addTodo(
            @PathVariable Long taskId,
            @RequestBody AddTodoItemRequest request,
            @RequestHeader(value = HDR_TOKEN, required = false) String groupToken,
            Authentication authentication
    ) {
        GroupService.TodoItemView view = groupService.addTodoItem(authentication.getName(), taskId, request.label(), groupToken);
        return withRefreshedToken(view, view.refreshedGroupToken());
    }

    @DeleteMapping("/todos/{itemId}")
    public ResponseEntity<Void> deleteTodo(
            @PathVariable Long itemId,
            @RequestHeader(value = HDR_TOKEN, required = false) String groupToken,
            Authentication authentication
    ) {
        String refreshed = groupService.deleteTodoItem(authentication.getName(), itemId, groupToken);
        return withRefreshedToken(null, refreshed);
    }

    @PostMapping("/tasks/{taskId}/complete")
    public ResponseEntity<Map<String, Object>> toggleTaskCompletion(
            @PathVariable Long taskId,
            @RequestHeader(value = HDR_TOKEN, required = false) String groupToken,
            Authentication authentication
    ) {
        Map<String, Object> res = groupService.toggleTaskCompletion(authentication.getName(), taskId, groupToken);
        Object tok = res.get("refreshedGroupToken");
        return withRefreshedToken(res, tok instanceof String s ? s : null);
    }

    @DeleteMapping("/tasks/{taskId}")
    public ResponseEntity<Void> deleteTask(
            @PathVariable Long taskId,
            @RequestHeader(value = HDR_TOKEN, required = false) String groupToken,
            Authentication authentication
    ) {
        String refreshed = groupService.deleteTask(authentication.getName(), taskId, groupToken);
        return withRefreshedToken(null, refreshed);
    }
}
