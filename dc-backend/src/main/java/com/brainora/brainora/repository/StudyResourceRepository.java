package com.brainora.brainora.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.brainora.brainora.entity.StudyResource;

@Repository
public interface StudyResourceRepository
        extends JpaRepository<StudyResource, Long> {

    List<StudyResource> findAllByOrderByUploadedAtDesc();

    List<StudyResource> findByUploader_EmailOrderByUploadedAtDesc(
            String email
    );

    Optional<StudyResource> findByIdAndUploader_Email(
            Long id,
            String email
    );

    // Find a resource using its SHA-256 hash
    Optional<StudyResource> findByFileHash(String fileHash);

}