package com.brainora.brainora.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.brainora.brainora.entity.Note;

public interface NoteRepository extends JpaRepository<Note, Long> {
    List<Note> findByUserIdAndTrashedOrderByPinnedDescUpdatedAtDesc(Long userId, boolean trashed);
    List<Note> findByUserIdOrderByPinnedDescUpdatedAtDesc(Long userId);
}
