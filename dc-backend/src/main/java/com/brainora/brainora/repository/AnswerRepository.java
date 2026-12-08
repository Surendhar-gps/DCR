package com.brainora.brainora.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.brainora.brainora.entity.Answer;

@Repository
public interface AnswerRepository extends JpaRepository<Answer, Long> {

    List<Answer> findByQuestionIdInOrderByCreatedAtAsc(Collection<Long> questionIds);

    void deleteByQuestionId(Long questionId);

    // Did this student already earn credits for solving this question?
    boolean existsByQuestionIdAndAuthorIdAndCreditsEarnedGreaterThan(
            Long questionId,
            Long authorId,
            BigDecimal amount
    );

    // A student's credited solutions (Credit System tab)
    List<Answer> findByAuthorIdAndCreditsEarnedGreaterThan(Long authorId, BigDecimal amount);

    // Every credited solution (Leaderboard)
    List<Answer> findByCreditsEarnedGreaterThan(BigDecimal amount);
}