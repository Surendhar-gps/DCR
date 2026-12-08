package com.brainora.brainora.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.brainora.brainora.entity.Answer;
import com.brainora.brainora.entity.Contribution;
import com.brainora.brainora.entity.ResourceAccess;
import com.brainora.brainora.entity.StudyResource;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.AnswerRepository;
import com.brainora.brainora.repository.ContributionRepository;
import com.brainora.brainora.repository.ResourceAccessRepository;
import com.brainora.brainora.repository.StudyResourceRepository;
import com.brainora.brainora.repository.UserRepository;

/**
 * Two rankings: who has the most credits and who has uploaded the most
 * resources. Students with the same score share a rank.
 *
 *   rank 1 to 3   -> GOLD
 *   rank 4 to 6   -> SILVER
 *   rank 7 to 11  -> BRONZE
 *
 * A student with a score of 0 never gets a medal.
 */
@Service
public class LeaderboardService {

    static final int LIST_SIZE = 20;

    private final UserRepository userRepository;
    private final ContributionRepository contributionRepository;
    private final ResourceAccessRepository accessRepository;
    private final StudyResourceRepository resourceRepository;
    private final AnswerRepository answerRepository;

    public LeaderboardService(
            UserRepository userRepository,
            ContributionRepository contributionRepository,
            ResourceAccessRepository accessRepository,
            StudyResourceRepository resourceRepository,
            AnswerRepository answerRepository
    ) {
        this.userRepository = userRepository;
        this.contributionRepository = contributionRepository;
        this.accessRepository = accessRepository;
        this.resourceRepository = resourceRepository;
        this.answerRepository = answerRepository;
    }

    public record Entry(
            int rank,
            String name,
            String campus,
            BigDecimal credits,
            long resources,
            String medal,
            boolean me
    ) {
    }

    public record Board(List<Entry> entries, Entry me) {
    }

    public record Result(Board credits, Board resources) {
    }

    private record Row(User user, BigDecimal credits, long resources) {
    }

    @Transactional(readOnly = true)
    public Result leaderboard(String email) {

        Map<Long, BigDecimal> earned = new HashMap<>();

        for (Contribution c : contributionRepository.findAll()) {
            earned.merge(c.getStudent().getId(), c.getCreditsEarned(), BigDecimal::add);
        }

        // Credits for solving questions count on the credits board too
        for (Answer a : answerRepository.findByCreditsEarnedGreaterThan(BigDecimal.ZERO)) {
            earned.merge(a.getAuthorId(), a.getCreditsEarned(), BigDecimal::add);
        }

        Map<Long, BigDecimal> spent = new HashMap<>();

        for (ResourceAccess a : accessRepository.findAll()) {
            spent.merge(a.getUserId(), a.getCost(), BigDecimal::add);
        }

        Map<Long, Long> uploads = new HashMap<>();

        for (StudyResource r : resourceRepository.findAll()) {
            uploads.merge(r.getUploader().getId(), 1L, Long::sum);
        }

        List<Row> rows = new ArrayList<>();

        for (User user : userRepository.findAll()) {

            BigDecimal credits = earned.getOrDefault(user.getId(), BigDecimal.ZERO)
                    .subtract(spent.getOrDefault(user.getId(), BigDecimal.ZERO))
                    .setScale(2, RoundingMode.HALF_UP);

            rows.add(new Row(user, credits, uploads.getOrDefault(user.getId(), 0L)));
        }

        return new Result(
                board(rows, Row::credits, email),
                board(rows, row -> BigDecimal.valueOf(row.resources()), email)
        );
    }

    private Board board(List<Row> rows, Function<Row, BigDecimal> score, String email) {

        List<Row> sorted = new ArrayList<>(rows);

        sorted.sort(
                Comparator
                        .comparing(score, Comparator.reverseOrder())
                        .thenComparing(row -> row.user().getName().toLowerCase())
        );

        List<Entry> top = new ArrayList<>();
        Entry me = null;

        int rank = 0;
        BigDecimal previous = null;

        for (int i = 0; i < sorted.size(); i++) {

            Row row = sorted.get(i);
            BigDecimal value = score.apply(row);

            // Equal scores share the same rank
            if (previous == null || value.compareTo(previous) != 0) {
                rank = i + 1;
                previous = value;
            }

            Entry entry = new Entry(
                    rank,
                    row.user().getName(),
                    row.user().getCampus(),
                    row.credits(),
                    row.resources(),
                    value.signum() > 0 ? medal(rank) : null,
                    row.user().getEmail().equalsIgnoreCase(email)
            );

            // Students with a score of 0 are not listed
            if (value.signum() > 0 && top.size() < LIST_SIZE) {
                top.add(entry);
            }

            if (entry.me()) {
                me = entry;
            }
        }

        return new Board(top, me);
    }

    private static String medal(int rank) {

        if (rank <= 3) return "GOLD";
        if (rank <= 6) return "SILVER";
        if (rank <= 11) return "BRONZE";

        return null;
    }
}