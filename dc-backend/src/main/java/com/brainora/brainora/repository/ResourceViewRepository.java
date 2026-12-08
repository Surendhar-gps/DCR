package com.brainora.brainora.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.brainora.brainora.entity.ResourceView;

@Repository
public interface ResourceViewRepository extends JpaRepository<ResourceView, Long> {

    boolean existsByResourceIdAndUserId(Long resourceId, Long userId);

    List<ResourceView> findByUserId(Long userId);

    void deleteByResourceId(Long resourceId);
}