package com.brainora.brainora.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import com.brainora.brainora.entity.ResourceRating;

@Repository
public interface ResourceRatingRepository
        extends JpaRepository<ResourceRating, Long> {

    Optional<ResourceRating> findByResourceIdAndUser_Email(
            Long resourceId,
            String email
    );

    List<ResourceRating> findByResourceId(Long resourceId);

    List<ResourceRating> findByUser_Email(String email);

    // Used when a resource is deleted (its ratings go with it)
    void deleteByResourceId(Long resourceId);

    // One row per rated resource: [resourceId, average, count]
    @Query("select r.resourceId, avg(r.rating), count(r) "
            + "from ResourceRating r group by r.resourceId")
    List<Object[]> summarize();
}