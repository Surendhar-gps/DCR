package com.brainora.brainora.service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.ResourceRating;
import com.brainora.brainora.entity.StudyResource;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.ResourceRatingRepository;
import com.brainora.brainora.repository.StudyResourceRepository;
import com.brainora.brainora.repository.UserRepository;

@Service
public class ResourceRatingService {

    // A resource needs this many "average" votes of weight before its own
    // average counts fully. It stops one 5-star vote from topping the list.
    private static final double PRIOR_WEIGHT = 3.0;

    private final ResourceRatingRepository ratingRepository;
    private final StudyResourceRepository resourceRepository;
    private final UserRepository userRepository;

    public ResourceRatingService(
            ResourceRatingRepository ratingRepository,
            StudyResourceRepository resourceRepository,
            UserRepository userRepository
    ) {
        this.ratingRepository = ratingRepository;
        this.resourceRepository = resourceRepository;
        this.userRepository = userRepository;
    }

    public record Summary(
            Long resourceId,
            double average,
            long count,
            Integer myRating
    ) {
    }

    public record TopItem(
            Long resourceId,
            double average,
            long count,
            double score
    ) {
    }

    // Save or change the logged-in student's rating for a resource.
    @Transactional
    public Summary rate(String email, Long resourceId, Integer rating) {

        if (rating == null || rating < 1 || rating > 5) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Rating must be between 1 and 5"
            );
        }

        StudyResource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Resource not found"
                ));

        // Null-safe: an old resource without an uploader must not cause a 500.
        if (resource.getUploader() != null
                && resource.getUploader().getEmail() != null
                && resource.getUploader().getEmail().equalsIgnoreCase(email)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "You cannot rate your own resource"
            );
        }

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "User not found"
                ));

        ResourceRating entry = ratingRepository
                .findByResourceIdAndUser_Email(resourceId, email)
                .orElseGet(() -> {
                    ResourceRating created = new ResourceRating();
                    created.setResourceId(resourceId);
                    created.setUser(user);
                    return created;
                });

        entry.setRating(rating);
        ratingRepository.saveAndFlush(entry);

        return summaryFor(resourceId, rating);
    }

    private Summary summaryFor(Long resourceId, Integer myRating) {

        List<ResourceRating> all = ratingRepository.findByResourceId(resourceId);

        double average = all.stream()
                .mapToInt(ResourceRating::getRating)
                .average()
                .orElse(0);

        return new Summary(resourceId, round(average), all.size(), myRating);
    }

    // Average, count and my own rating for every rated resource.
    @Transactional(readOnly = true)
    public Map<Long, Summary> getSummaries(String email) {

        Map<Long, Integer> mine = new HashMap<>();

        for (ResourceRating entry : ratingRepository.findByUser_Email(email)) {
            mine.put(entry.getResourceId(), entry.getRating());
        }

        Map<Long, Summary> result = new HashMap<>();

        for (Object[] row : ratingRepository.summarize()) {

            Long resourceId = ((Number) row[0]).longValue();
            double average = ((Number) row[1]).doubleValue();
            long count = ((Number) row[2]).longValue();

            result.put(
                    resourceId,
                    new Summary(resourceId, round(average), count,
                            mine.get(resourceId))
            );
        }

        return result;
    }

    // Best resources first, for the "Stay Updated" section on the home page.
    @Transactional(readOnly = true)
    public List<TopItem> getTop(int limit) {

        List<Object[]> rows = ratingRepository.summarize();

        if (rows.isEmpty()) {
            return List.of();
        }

        Set<Long> existing = resourceRepository
                .findAllById(
                        rows.stream()
                                .map(row -> ((Number) row[0]).longValue())
                                .toList()
                )
                .stream()
                .map(StudyResource::getId)
                .collect(Collectors.toSet());

        double totalPoints = 0;
        long totalVotes = 0;

        for (Object[] row : rows) {
            double average = ((Number) row[1]).doubleValue();
            long count = ((Number) row[2]).longValue();

            totalPoints += average * count;
            totalVotes += count;
        }

        // Average of all ratings in the app (the "prior")
        double globalAverage = totalVotes == 0 ? 0 : totalPoints / totalVotes;

        return rows.stream()
                .filter(row -> existing.contains(((Number) row[0]).longValue()))
                .map(row -> {
                    Long resourceId = ((Number) row[0]).longValue();
                    double average = ((Number) row[1]).doubleValue();
                    long count = ((Number) row[2]).longValue();

                    double score = (count / (count + PRIOR_WEIGHT)) * average
                            + (PRIOR_WEIGHT / (count + PRIOR_WEIGHT)) * globalAverage;

                    return new TopItem(resourceId, round(average), count, score);
                })
                .sorted(Comparator
                        .comparingDouble(TopItem::score).reversed()
                        .thenComparing(
                                Comparator.comparingLong(TopItem::count).reversed()
                        ))
                .limit(Math.max(1, Math.min(limit, 20)))
                .toList();
    }

    // Call this from your existing "delete resource" code so a deleted
    // resource's ratings are removed with it.
    @Transactional
    public void deleteForResource(Long resourceId) {
        ratingRepository.deleteByResourceId(resourceId);
    }

    private double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}