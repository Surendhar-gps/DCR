package com.brainora.brainora.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.brainora.brainora.entity.Contribution;
import com.brainora.brainora.entity.ResourceReview;
import com.brainora.brainora.entity.ResourceView;
import com.brainora.brainora.entity.StudyResource;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.ContributionRepository;
import com.brainora.brainora.repository.ResourceReviewRepository;
import com.brainora.brainora.repository.ResourceViewRepository;
import com.brainora.brainora.repository.StudyResourceRepository;
import com.brainora.brainora.repository.UserRepository;

/**
 * Decides which resources are the "top three" for each topic.
 *
 * Similar resources = same subject + same type (for example all
 * "Data Structures" Notes). Inside one group:
 *
 *   score = (3 * priorFromQuality + sum of star ratings) / (3 + number of ratings)
 *
 * - priorFromQuality maps the readability score (0-100) to 1-5 stars.
 *   A new upload with no ratings is ranked by its readability only.
 *   Every real rating then counts more and more.
 * - Poor, hard-to-read documents (readability below MIN_QUALITY) are not
 *   featured, unless students rate them well (2+ ratings, average 3.5+)
 *   or nothing better exists in the group.
 *
 * To change the rules, edit the constants below.
 */
@Service
public class ResourceRankingService {

    public static final int TOP_N = 3;

    static final int MIN_QUALITY = 40;
    static final double PRIOR_WEIGHT = 3.0;
    static final int DEFAULT_QUALITY = 50;
    static final int OVERRIDE_MIN_RATINGS = 2;
    static final double OVERRIDE_MIN_AVERAGE = 3.5;

    public record RankInfo(
            Double averageRating,
            int ratingCount,
            Integer qualityScore,
            double rankScore,
            int groupRank,
            int groupSize,
            boolean featured,
            boolean viewedByMe,
            Integer myRating,
            boolean canRate,
            boolean contributedByMe,
            String topic
    ) {
    }

    private final StudyResourceRepository resourceRepository;
    private final ResourceReviewRepository reviewRepository;
    private final ResourceViewRepository viewRepository;
    private final ContributionRepository contributionRepository;
    private final UserRepository userRepository;

    public ResourceRankingService(
            StudyResourceRepository resourceRepository,
            ResourceReviewRepository reviewRepository,
            ResourceViewRepository viewRepository,
            ContributionRepository contributionRepository,
            UserRepository userRepository
    ) {
        this.resourceRepository = resourceRepository;
        this.reviewRepository = reviewRepository;
        this.viewRepository = viewRepository;
        this.contributionRepository = contributionRepository;
        this.userRepository = userRepository;
    }

    private static class Entry {
        StudyResource resource;
        Double average;
        int count;
        int quality;
        double score;
        boolean eligible;
    }

    // Ranking information for every resource, as seen by one student.
    @Transactional(readOnly = true)
    public Map<Long, RankInfo> compute(String email) {

        List<StudyResource> resources = resourceRepository.findAll();

        Map<Long, List<ResourceReview>> reviewsByResource = reviewRepository
                .findAll()
                .stream()
                .collect(Collectors.groupingBy(ResourceReview::getResourceId));

        Long userId = userRepository.findByEmail(email)
                .map(User::getId)
                .orElse(null);

        Set<Long> viewed = new HashSet<>();
        Set<Long> contributed = new HashSet<>();
        Map<Long, Integer> myRatings = new HashMap<>();

        if (userId != null) {

            for (ResourceView view : viewRepository.findByUserId(userId)) {
                viewed.add(view.getResourceId());
            }

            for (Contribution contribution : contributionRepository
                    .findByStudent_EmailOrderByContributedAtDesc(email)) {
                contributed.add(contribution.getResourceId());
            }

            for (ResourceReview review : reviewRepository.findAll()) {
                if (userId.equals(review.getReviewerId())) {
                    myRatings.put(review.getResourceId(), review.getRating());
                }
            }
        }

        // Put similar resources in the same group
        Map<String, List<Entry>> groups = new HashMap<>();

        for (StudyResource resource : resources) {

            List<ResourceReview> reviews = reviewsByResource
                    .getOrDefault(resource.getId(), List.of());

            Entry entry = new Entry();
            entry.resource = resource;
            entry.count = reviews.size();
            entry.average = reviews.isEmpty()
                    ? null
                    : reviews.stream()
                            .mapToInt(ResourceReview::getRating)
                            .average()
                            .orElse(0);

            entry.quality = resource.getQualityScore() == null
                    ? DEFAULT_QUALITY
                    : resource.getQualityScore();

            double prior = 1.0 + 4.0 * (entry.quality / 100.0);
            double sum = reviews.stream().mapToInt(ResourceReview::getRating).sum();

            entry.score = (PRIOR_WEIGHT * prior + sum) / (PRIOR_WEIGHT + entry.count);

            entry.eligible = entry.quality >= MIN_QUALITY
                    || (entry.count >= OVERRIDE_MIN_RATINGS
                            && entry.average != null
                            && entry.average >= OVERRIDE_MIN_AVERAGE);

            groups.computeIfAbsent(groupKey(resource), key -> new ArrayList<>())
                    .add(entry);
        }

        Map<Long, RankInfo> result = new HashMap<>();

        for (List<Entry> group : groups.values()) {

            group.sort(
                    Comparator
                            .comparing((Entry e) -> e.eligible ? 0 : 1)
                            .thenComparing((Entry e) -> -e.score)
                            .thenComparing(
                                    (Entry e) -> e.resource.getUploadedAt(),
                                    Comparator.nullsLast(Comparator.reverseOrder())
                            )
                            .thenComparing((Entry e) -> -e.resource.getId())
            );

            boolean anyEligible = group.stream().anyMatch(e -> e.eligible);

            for (int i = 0; i < group.size(); i++) {

                Entry entry = group.get(i);
                Long id = entry.resource.getId();
                int rank = i + 1;

                boolean featured = rank <= TOP_N && (entry.eligible || !anyEligible);

                boolean isMine = contributed.contains(id)
                        || (userId != null
                                && entry.resource.getUploader().getId().equals(userId));

                boolean wasViewed = viewed.contains(id);

                Double average = entry.average == null
                        ? null
                        : Math.round(entry.average * 10.0) / 10.0;

                result.put(id, new RankInfo(
                        average,
                        entry.count,
                        entry.quality,
                        Math.round(entry.score * 100.0) / 100.0,
                        rank,
                        group.size(),
                        featured,
                        wasViewed,
                        myRatings.get(id),
                        wasViewed && !isMine,
                        isMine,
                        topicOf(entry.resource)
                ));
            }
        }

        return result;
    }

    // Subject name shown as the category in the Resources tab
    static String topicOf(StudyResource resource) {
        String subject = resource.getSubject();
        return subject == null || subject.isBlank() ? "Other" : subject.trim();
    }

    // Same subject + same type = similar resources.
    // Resources with no subject ("Other") are never compared with each other.
    private static String groupKey(StudyResource resource) {

        String subject = resource.getSubject() == null
                ? ""
                : resource.getSubject().trim().toLowerCase();

        if (subject.isEmpty()) {
            return "single:" + resource.getId();
        }

        String type = resource.getResourceType() == null
                ? ""
                : resource.getResourceType().trim().toLowerCase();

        return subject + "|" + type;
    }
}