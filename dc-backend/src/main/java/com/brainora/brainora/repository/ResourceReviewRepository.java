package com.brainora.brainora.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.brainora.brainora.entity.ResourceReview;

@Repository
public interface ResourceReviewRepository extends JpaRepository<ResourceReview, Long> {

    Optional<ResourceReview> findByResourceIdAndReviewerId(Long resourceId, Long reviewerId);

    List<ResourceReview> findByResourceId(Long resourceId);

    void deleteByResourceId(Long resourceId);
}