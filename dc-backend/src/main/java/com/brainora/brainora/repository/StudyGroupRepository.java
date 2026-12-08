package com.brainora.brainora.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.brainora.brainora.entity.StudyGroup;

public interface StudyGroupRepository extends JpaRepository<StudyGroup, Long> {
    Optional<StudyGroup> findByInviteCodeIgnoreCase(String inviteCode);
}
