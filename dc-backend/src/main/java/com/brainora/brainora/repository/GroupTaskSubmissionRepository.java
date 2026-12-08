package com.brainora.brainora.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.brainora.brainora.entity.GroupTaskSubmission;

public interface GroupTaskSubmissionRepository extends JpaRepository<GroupTaskSubmission, Long> {
    List<GroupTaskSubmission> findByTaskIdIn(List<Long> taskIds);
    Optional<GroupTaskSubmission> findByTaskIdAndUserId(Long taskId, Long userId);
    void deleteByTaskId(Long taskId);
}
