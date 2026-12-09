package com.brainora.brainora.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.brainora.brainora.entity.UserAvatarData;

public interface UserAvatarRepository extends JpaRepository<UserAvatarData, Long> {
}
