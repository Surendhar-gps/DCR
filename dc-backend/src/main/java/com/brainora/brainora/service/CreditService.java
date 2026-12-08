package com.brainora.brainora.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.Answer;
import com.brainora.brainora.entity.Contribution;
import com.brainora.brainora.entity.Question;
import com.brainora.brainora.entity.ResourceAccess;
import com.brainora.brainora.entity.StudyResource;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.enums.ContributionType;
import com.brainora.brainora.repository.AnswerRepository;
import com.brainora.brainora.repository.ContributionRepository;
import com.brainora.brainora.repository.QuestionRepository;
import com.brainora.brainora.repository.ResourceAccessRepository;
import com.brainora.brainora.repository.StudyResourceRepository;
import com.brainora.brainora.repository.UserRepository;

/**
 * Credit balance and the rules for opening resources.
 *
 *   balance = credits earned (uploads + solved questions)
 *             - credits spent (opening resources)
 *
 * Opening a resource (Preview or Download) for the FIRST time is one access:
 *   - your own uploads are always free
 *   - opening the same resource again is free
 *   - you get BASE_FREE_ACCESSES free accesses to start with, plus one more
 *     for every UPLOADS_PER_EXTRA_FREE successful (original) uploads
 *   - after that each new resource costs ACCESS_COST credits
 *
 * To change the rules, edit the constants below.
 */
@Service
public class CreditService {

    public static final BigDecimal ACCESS_COST = new BigDecimal("2.50");
    public static final int BASE_FREE_ACCESSES = 2;
    public static final int UPLOADS_PER_EXTRA_FREE = 3;

    // Credits for solving a question under your own name (once per question)
    public static final BigDecimal SOLUTION_CREDITS = new BigDecimal("2.00");

    private final ContributionRepository contributionRepository;
    private final ResourceAccessRepository accessRepository;
    private final UserRepository userRepository;
    private final StudyResourceRepository resourceRepository;
    private final AnswerRepository answerRepository;
    private final QuestionRepository questionRepository;

    public CreditService(
            ContributionRepository contributionRepository,
            ResourceAccessRepository accessRepository,
            UserRepository userRepository,
            StudyResourceRepository resourceRepository,
            AnswerRepository answerRepository,
            QuestionRepository questionRepository
    ) {
        this.contributionRepository = contributionRepository;
        this.accessRepository = accessRepository;
        this.userRepository = userRepository;
        this.resourceRepository = resourceRepository;
        this.answerRepository = answerRepository;
        this.questionRepository = questionRepository;
    }

    public record Summary(
            BigDecimal balance,
            BigDecimal earned,
            BigDecimal spent,
            int freeTotal,
            int freeUsed,
            int freeLeft,
            int successfulUploads,
            int uploadsToNextFree,
            BigDecimal accessCost,
            int baseFreeAccesses,
            int uploadsPerExtraFree,
            List<Long> openedResourceIds,
            BigDecimal solvingCredits,
            int solvedQuestions
    ) {
    }

    // kind: EARNED (+credits), SPENT (-credits) or FREE (a free access)
    public record HistoryItem(
            String kind,
            String label,
            String title,
            BigDecimal amount,
            LocalDateTime at,
            Long resourceId
    ) {
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found"
                ));
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static String format(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    // Credits the student can spend right now
    @Transactional(readOnly = true)
    public BigDecimal getBalance(String email) {
        return summary(email).balance();
    }

    @Transactional(readOnly = true)
    public Summary summary(String email) {

        User user = findUser(email);

        List<Contribution> contributions = contributionRepository
                .findByStudent_EmailOrderByContributedAtDesc(email);

        List<ResourceAccess> accesses = accessRepository
                .findByUserIdOrderByAccessedAtDesc(user.getId());

        // Credits for solving questions (solutions posted under your name)
        List<Answer> solved = answerRepository
                .findByAuthorIdAndCreditsEarnedGreaterThan(user.getId(), BigDecimal.ZERO);

        BigDecimal solvingCredits = solved.stream()
                .map(Answer::getCreditsEarned)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal earned = contributions.stream()
                .map(Contribution::getCreditsEarned)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .add(solvingCredits);

        BigDecimal spent = accesses.stream()
                .map(ResourceAccess::getCost)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        int uploads = (int) contributions.stream()
                .filter(c -> c.getContributionType() == ContributionType.ORIGINAL)
                .count();

        int freeTotal = BASE_FREE_ACCESSES + uploads / UPLOADS_PER_EXTRA_FREE;

        int freeUsed = (int) accesses.stream()
                .filter(ResourceAccess::isFree)
                .count();

        int freeLeft = Math.max(0, freeTotal - freeUsed);

        int toNext = UPLOADS_PER_EXTRA_FREE - (uploads % UPLOADS_PER_EXTRA_FREE);

        return new Summary(
                money(earned.subtract(spent)),
                money(earned),
                money(spent),
                freeTotal,
                freeUsed,
                freeLeft,
                uploads,
                toNext,
                ACCESS_COST,
                BASE_FREE_ACCESSES,
                UPLOADS_PER_EXTRA_FREE,
                accesses.stream().map(ResourceAccess::getResourceId).toList(),
                money(solvingCredits),
                solved.size()
        );
    }

    // Called before a resource is opened. Records the access and takes the
    // credits, or throws 402 when the student cannot pay.
    @Transactional
    public void chargeForAccess(Long resourceId, String email) {

        User user = findUser(email);

        StudyResource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Resource not found"
                ));

        // Your own uploads (and files you also uploaded) are free
        if (resource.getUploader().getId().equals(user.getId())
                || contributionRepository.existsByResourceIdAndStudent_Id(
                        resourceId, user.getId())) {
            return;
        }

        // Already opened before: free to open again
        if (accessRepository.existsByResourceIdAndUserId(resourceId, user.getId())) {
            return;
        }

        Summary summary = summary(email);

        ResourceAccess access = new ResourceAccess();
        access.setResourceId(resourceId);
        access.setUserId(user.getId());

        if (summary.freeLeft() > 0) {

            access.setFree(true);
            access.setCost(BigDecimal.ZERO);

        } else if (summary.balance().compareTo(ACCESS_COST) >= 0) {

            access.setFree(false);
            access.setCost(ACCESS_COST);

        } else {

            throw new ResponseStatusException(
                    HttpStatus.PAYMENT_REQUIRED,
                    "Not enough credits. Opening a new resource costs "
                            + format(ACCESS_COST) + " credits and your balance is "
                            + format(summary.balance())
                            + ". Upload resources to earn more credits."
            );
        }

        accessRepository.save(access);
    }

    // Earned, spent and free accesses, newest first
    @Transactional(readOnly = true)
    public List<HistoryItem> history(String email) {

        User user = findUser(email);

        List<Contribution> contributions = contributionRepository
                .findByStudent_EmailOrderByContributedAtDesc(email);

        List<ResourceAccess> accesses = accessRepository
                .findByUserIdOrderByAccessedAtDesc(user.getId());

        List<Answer> solved = answerRepository
                .findByAuthorIdAndCreditsEarnedGreaterThan(user.getId(), BigDecimal.ZERO);

        List<Long> ids = new ArrayList<>();
        contributions.forEach(c -> ids.add(c.getResourceId()));
        accesses.forEach(a -> ids.add(a.getResourceId()));

        Map<Long, String> titles = resourceRepository.findAllById(ids)
                .stream()
                .collect(Collectors.toMap(
                        StudyResource::getId,
                        StudyResource::getTitle,
                        (a, b) -> a
                ));

        Map<Long, String> questionTitles = questionRepository
                .findAllById(solved.stream().map(Answer::getQuestionId).toList())
                .stream()
                .collect(Collectors.toMap(
                        Question::getId,
                        Question::getTitle,
                        (a, b) -> a
                ));

        List<HistoryItem> items = new ArrayList<>();

        for (Contribution c : contributions) {

            if (c.getCreditsEarned().signum() <= 0) {
                continue;
            }

            items.add(new HistoryItem(
                    "EARNED",
                    c.getContributionType() == ContributionType.ORIGINAL
                            ? "Uploaded a resource"
                            : "Uploaded a duplicate",
                    titles.getOrDefault(c.getResourceId(), "Removed resource"),
                    money(c.getCreditsEarned()),
                    c.getContributedAt(),
                    c.getResourceId()
            ));
        }

        for (Answer a : solved) {

            items.add(new HistoryItem(
                    "EARNED",
                    "Solved a question",
                    questionTitles.getOrDefault(a.getQuestionId(), "Removed question"),
                    money(a.getCreditsEarned()),
                    a.getCreatedAt(),
                    null
            ));
        }

        for (ResourceAccess a : accesses) {

            items.add(new HistoryItem(
                    a.isFree() ? "FREE" : "SPENT",
                    a.isFree() ? "Opened with a free access" : "Opened a resource",
                    titles.getOrDefault(a.getResourceId(), "Removed resource"),
                    a.isFree() ? BigDecimal.ZERO : money(a.getCost().negate()),
                    a.getAccessedAt(),
                    a.getResourceId()
            ));
        }

        return items.stream()
                .sorted(Comparator.comparing(
                        HistoryItem::at,
                        Comparator.nullsLast(Comparator.reverseOrder())
                ))
                .limit(100)
                .toList();
    }
}