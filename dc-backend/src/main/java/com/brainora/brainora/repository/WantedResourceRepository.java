package com.brainora.brainora.repository;

import java.time.LocalDateTime;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.brainora.brainora.entity.WantedResource;

@Repository
public interface WantedResourceRepository extends JpaRepository<WantedResource, Long> {

    boolean existsByRequesterIdAndTitleKeyAndCreatedAtAfter(
            Long requesterId,
            String titleKey,
            LocalDateTime after
    );

    long countByRequesterIdAndCreatedAtAfter(Long requesterId, LocalDateTime after);
}
