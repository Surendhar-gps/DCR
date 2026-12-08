package com.brainora.brainora.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.brainora.brainora.entity.ResourceRequest;

@Repository
public interface ResourceRequestRepository extends JpaRepository<ResourceRequest, Long> {

    boolean existsByResourceIdAndRequesterId(Long resourceId, Long requesterId);

    long countByResourceId(Long resourceId);
}
