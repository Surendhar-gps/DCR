package com.brainora.brainora.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.brainora.brainora.entity.RegistrationLockout;

public interface RegistrationLockoutRepository extends JpaRepository<RegistrationLockout, String> {
}
