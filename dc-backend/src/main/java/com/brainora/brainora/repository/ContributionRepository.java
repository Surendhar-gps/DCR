package com.brainora.brainora.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.brainora.brainora.entity.Contribution;
import com.brainora.brainora.enums.ContributionType;

@Repository
public interface ContributionRepository
        extends JpaRepository<Contribution, Long> {

    List<Contribution> findByResourceId(Long resourceId);

    List<Contribution> findByStudent_Id(Long studentId);

    boolean existsByResourceIdAndStudent_IdAndContributionType(
            Long resourceId,
            Long studentId,
            ContributionType contributionType
    );

    long countByResourceId(Long resourceId);

    boolean existsByResourceIdAndStudent_Id(
            Long resourceId,
            Long studentId
    );

    // One student's contribution to one resource (used to remove a duplicate)
    Optional<Contribution> findByResourceIdAndStudent_Email(
            Long resourceId,
            String email
    );

    // All contributions (original uploads and duplicate uploads) of one student
    List<Contribution> findByStudent_EmailOrderByContributedAtDesc(String email);

    // Used when a resource is deleted (its credits are removed with it)
    void deleteByResourceId(Long resourceId);
}