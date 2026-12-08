package com.brainora.brainora.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.brainora.brainora.dto.AttachmentMeta;
import com.brainora.brainora.entity.QuestionAttachment;

@Repository
public interface QuestionAttachmentRepository
        extends JpaRepository<QuestionAttachment, Long> {

    // Only the details are read here, never the file bytes
    @Query("select new com.brainora.brainora.dto.AttachmentMeta("
            + "a.id, a.questionId, a.answerId, a.filename, a.sizeBytes) "
            + "from QuestionAttachment a where a.questionId in :ids")
    List<AttachmentMeta> findMetaByQuestionIds(@Param("ids") Collection<Long> ids);

    @Query("select new com.brainora.brainora.dto.AttachmentMeta("
            + "a.id, a.questionId, a.answerId, a.filename, a.sizeBytes) "
            + "from QuestionAttachment a where a.answerId in :ids")
    List<AttachmentMeta> findMetaByAnswerIds(@Param("ids") Collection<Long> ids);

    // Duplicate check: which of these answers already carry the same PDF?
    // Only answer ids are read, never the file bytes.
    @Query("select a.answerId from QuestionAttachment a "
            + "where a.answerId in :ids and a.fileHash = :hash")
    List<Long> findAnswerIdsByFileHash(
            @Param("ids") Collection<Long> ids,
            @Param("hash") String hash
    );

    @Query("select a.answerId from QuestionAttachment a "
            + "where a.answerId in :ids and a.textHash = :hash")
    List<Long> findAnswerIdsByTextHash(
            @Param("ids") Collection<Long> ids,
            @Param("hash") String hash
    );

    void deleteByQuestionId(Long questionId);

    void deleteByAnswerId(Long answerId);

    void deleteByAnswerIdIn(Collection<Long> answerIds);
}
