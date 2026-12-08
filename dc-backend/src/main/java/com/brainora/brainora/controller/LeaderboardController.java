package com.brainora.brainora.controller;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.brainora.brainora.service.LeaderboardService;

@RestController
@RequestMapping("/api/leaderboard")
public class LeaderboardController {

    private final LeaderboardService leaderboardService;

    public LeaderboardController(LeaderboardService leaderboardService) {
        this.leaderboardService = leaderboardService;
    }

    // { credits: {entries, me}, resources: {entries, me} }
    @GetMapping
    public LeaderboardService.Result leaderboard(Authentication authentication) {
        return leaderboardService.leaderboard(authentication.getName());
    }
}
