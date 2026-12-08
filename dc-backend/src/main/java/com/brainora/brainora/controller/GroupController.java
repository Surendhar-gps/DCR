package com.brainora.brainora.controller;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.brainora.brainora.entity.GroupBannerData;
import com.brainora.brainora.service.GroupService;

@RestController
@RequestMapping("/api/groups")
public class GroupController {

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

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    @GetMapping
    public List<GroupService.GroupSummary> listMyGroups(Authentication authentication) {
        return groupService.listMyGroups(authentication.getName());
    }

    @PostMapping
    public GroupService.GroupDetail createGroup(
            @RequestBody CreateGroupRequest request,
            Authentication authentication
    ) {
        return groupService.createGroup(
                authentication.getName(),
                request.name(),
                request.description(),
                request.memberIds(),
                Boolean.TRUE.equals(request.privateGroup()),
                request.bannerColor()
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
    public GroupService.GroupDetail uploadBanner(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file,
            Authentication authentication
    ) {
        return groupService.uploadBanner(authentication.getName(), id, file);
    }

    @DeleteMapping("/{id}/banner")
    public GroupService.GroupDetail resetBanner(
            @PathVariable Long id,
            Authentication authentication
    ) {
        return groupService.resetBanner(authentication.getName(), id);
    }

    @GetMapping("/{id}")
    public GroupService.GroupDetail getGroup(
            @PathVariable Long id,
            Authentication authentication
    ) {
        return groupService.getGroupDetail(authentication.getName(), id);
    }

    @DeleteMapping("/{id}")
    public void deleteGroup(
            @PathVariable Long id,
            Authentication authentication
    ) {
        groupService.deleteGroup(authentication.getName(), id);
    }

    @PostMapping("/{id}/leave")
    public void leaveGroup(
            @PathVariable Long id,
            Authentication authentication
    ) {
        groupService.leaveGroup(authentication.getName(), id);
    }

    @PostMapping("/join/{inviteCode}")
    public GroupService.GroupDetail joinByInviteCode(
            @PathVariable String inviteCode,
            Authentication authentication
    ) {
        return groupService.joinByInviteCode(authentication.getName(), inviteCode);
    }

    @PostMapping("/{id}/members")
    public GroupService.GroupDetail addMembers(
            @PathVariable Long id,
            @RequestBody AddMembersRequest request,
            Authentication authentication
    ) {
        return groupService.addMembers(authentication.getName(), id, request.userIds());
    }

    @PostMapping("/{id}/tasks")
    public GroupService.GroupDetail createTask(
            @PathVariable Long id,
            @RequestBody CreateTaskRequest request,
            Authentication authentication
    ) {
        return groupService.createTask(
                authentication.getName(),
                id,
                request.taskType(),
                request.title(),
                request.description(),
                request.priority(),
                request.dueAt(),
                request.assigneeIds(),
                request.taggedResourceIds(),
                request.todoItems()
        );
    }

    @PostMapping("/todos/{itemId}/toggle")
    public GroupService.TodoItemView toggleTodo(
            @PathVariable Long itemId,
            Authentication authentication
    ) {
        return groupService.toggleTodoItem(authentication.getName(), itemId);
    }

    @PostMapping("/tasks/{taskId}/todos")
    public GroupService.TodoItemView addTodo(
            @PathVariable Long taskId,
            @RequestBody AddTodoItemRequest request,
            Authentication authentication
    ) {
        return groupService.addTodoItem(authentication.getName(), taskId, request.label());
    }

    @DeleteMapping("/todos/{itemId}")
    public void deleteTodo(
            @PathVariable Long itemId,
            Authentication authentication
    ) {
        groupService.deleteTodoItem(authentication.getName(), itemId);
    }

    @PostMapping("/tasks/{taskId}/complete")
    public Map<String, Object> toggleTaskCompletion(
            @PathVariable Long taskId,
            Authentication authentication
    ) {
        return groupService.toggleTaskCompletion(authentication.getName(), taskId);
    }

    @DeleteMapping("/tasks/{taskId}")
    public void deleteTask(
            @PathVariable Long taskId,
            Authentication authentication
    ) {
        groupService.deleteTask(authentication.getName(), taskId);
    }
}
