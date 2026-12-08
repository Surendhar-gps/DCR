package com.brainora.brainora.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.brainora.brainora.entity.User;

// An INTERFACE only. Spring Data writes the real class and the SQL for you.
// JpaRepository<User, Long> = "manage User objects whose id type is Long"
public interface UserRepository extends JpaRepository<User, Long> {

    boolean existsByEmail(String email);        // Spring builds: SELECT ... WHERE email = ?
    Optional<User> findByEmail(String email);   // used at login (step 3)
}