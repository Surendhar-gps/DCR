package com.brainora.brainora.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.brainora.brainora.entity.ResourceAccess;

@Repository
public interface ResourceAccessRepository extends JpaRepository<ResourceAccess, Long> {

    boolean existsByResourceIdAndUserId(Long resourceId, Long userId);

    List<ResourceAccess> findByUserIdOrderByAccessedAtDesc(Long userId);
}
