package com.brainora.brainora.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.brainora.brainora.service.ResourceRatingService;

@RestController
@RequestMapping("/api/ratings")
public class ResourceRatingController {

    public record RatingRequest(Integer rating) {
    }

    private final ResourceRatingService ratingService;

    public ResourceRatingController(ResourceRatingService ratingService) {
        this.ratingService = ratingService;
    }

    // Rate (or change your rating of) one resource: body {"rating": 4}
    @PostMapping("/{resourceId}")
    public ResponseEntity<ResourceRatingService.Summary> rate(
            @PathVariable Long resourceId,
            @RequestBody RatingRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(
                ratingService.rate(
                        authentication.getName(),
                        resourceId,
                        request.rating()
                )
        );
    }

    // Average, count and my rating for every rated resource, keyed by id
    @GetMapping("/summary")
    public ResponseEntity<Map<Long, ResourceRatingService.Summary>> summary(
            Authentication authentication
    ) {
        return ResponseEntity.ok(
                ratingService.getSummaries(authentication.getName())
        );
    }

    // Top recommended resources (ids with their rating figures)
    @GetMapping("/top")
    public ResponseEntity<List<ResourceRatingService.TopItem>> top(
            @RequestParam(value = "limit", defaultValue = "6") int limit
    ) {
        return ResponseEntity.ok(ratingService.getTop(limit));
    }
}