package com.brainora.brainora.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.brainora.brainora.entity.PendingRegistration;

public interface PendingRegistrationRepository extends JpaRepository<PendingRegistration, String> {
    Optional<PendingRegistration> findByEmail(String email);
    void deleteByEmail(String email);
}
