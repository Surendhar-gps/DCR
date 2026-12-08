package com.brainora.brainora.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.brainora.brainora.entity.GroupTodoItem;

public interface GroupTodoItemRepository extends JpaRepository<GroupTodoItem, Long> {
    List<GroupTodoItem> findByTaskIdInOrderBySortOrderAscIdAsc(List<Long> taskIds);
    void deleteByTaskId(Long taskId);
}
