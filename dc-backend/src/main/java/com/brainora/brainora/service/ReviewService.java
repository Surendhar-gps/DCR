package com.brainora.brainora.service;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.ResourceReview;
import com.brainora.brainora.entity.ResourceView;
import com.brainora.brainora.entity.StudyResource;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.ContributionRepository;
import com.brainora.brainora.repository.ResourceReviewRepository;
import com.brainora.brainora.repository.ResourceViewRepository;
import com.brainora.brainora.repository.StudyResourceRepository;
import com.brainora.brainora.repository.UserRepository;

@Service
public class ReviewService {

    private final ResourceReviewRepository reviewRepository;
    private final ResourceViewRepository viewRepository;
    private final StudyResourceRepository resourceRepository;
    private final UserRepository userRepository;
    private final ContributionRepository contributionRepository;

    public ReviewService(
            ResourceReviewRepository reviewRepository,
            ResourceViewRepository viewRepository,
            StudyResourceRepository resourceRepository,
            UserRepository userRepository,
            ContributionRepository contributionRepository
    ) {
        this.reviewRepository = reviewRepository;
        this.viewRepository = viewRepository;
        this.resourceRepository = resourceRepository;
        this.userRepository = userRepository;
        this.contributionRepository = contributionRepository;
    }

    // Result sent back after a rating is saved
    public record RatingSummary(
            Double averageRating,
            int ratingCount,
            int myRating
    ) {
    }

    // Called when a student previews or downloads a resource.
    @Transactional
    public void recordView(Long resourceId, String email) {

        User user = userRepository.findByEmail(email).orElse(null);

        if (user == null) {
            return;
        }

        if (!viewRepository.existsByResourceIdAndUserId(resourceId, user.getId())) {

            ResourceView view = new ResourceView();
            view.setResourceId(resourceId);
            view.setUserId(user.getId());

            viewRepository.save(view);
        }
    }

    // Save or change the logged-in student's rating for a resource.
    @Transactional
    public RatingSummary submitRating(Long resourceId, String email, Integer rating) {

        if (rating == null || rating < 1 || rating > 5) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Rating must be between 1 and 5 stars."
            );
        }

        StudyResource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Resource not found"
                ));

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found"
                ));

        // You cannot rate your own upload, or a file you also uploaded.
        boolean isOwner = resource.getUploader().getId().equals(user.getId());

        boolean contributed = contributionRepository
                .existsByResourceIdAndStudent_Id(resourceId, user.getId());

        if (isOwner || contributed) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You cannot rate a resource you uploaded."
            );
        }

        // Only students who opened the resource can rate it.
        if (!viewRepository.existsByResourceIdAndUserId(resourceId, user.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Preview or download this resource before rating it."
            );
        }

        ResourceReview review = reviewRepository
                .findByResourceIdAndReviewerId(resourceId, user.getId())
                .orElseGet(ResourceReview::new);

        review.setResourceId(resourceId);
        review.setReviewerId(user.getId());
        review.setRating(rating);

        reviewRepository.save(review);

        List<ResourceReview> all = reviewRepository.findByResourceId(resourceId);

        double average = all.stream()
                .mapToInt(ResourceReview::getRating)
                .average()
                .orElse(0);

        return new RatingSummary(
                Math.round(average * 10.0) / 10.0,
                all.size(),
                rating
        );
    }

    // Ratings and views are removed with the resource.
    @Transactional
    public void deleteForResource(Long resourceId) {
        reviewRepository.deleteByResourceId(resourceId);
        viewRepository.deleteByResourceId(resourceId);
    }
}