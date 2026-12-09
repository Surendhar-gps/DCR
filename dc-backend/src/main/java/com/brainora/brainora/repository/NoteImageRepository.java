package com.brainora.brainora.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.brainora.brainora.entity.NoteImageData;

public interface NoteImageRepository extends JpaRepository<NoteImageData, Long> {
}
