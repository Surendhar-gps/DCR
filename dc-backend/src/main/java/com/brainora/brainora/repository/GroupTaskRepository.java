package com.brainora.brainora.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.brainora.brainora.entity.GroupTask;

public interface GroupTaskRepository extends JpaRepository<GroupTask, Long> {
    List<GroupTask> findByGroupIdOrderByCreatedAtDesc(Long groupId);
    void deleteByGroupId(Long groupId);
}
