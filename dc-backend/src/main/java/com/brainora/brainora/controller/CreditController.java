package com.brainora.brainora.controller;

import java.util.List;
import java.util.Map;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.brainora.brainora.service.CreditService;

@RestController
@RequestMapping("/api/credits")
public class CreditController {

    private final CreditService creditService;

    public CreditController(CreditService creditService) {
        this.creditService = creditService;
    }

    // Credit balance of the logged-in user (earned minus spent)
    @GetMapping("/me")
    public Map<String, Object> myCredits(Authentication authentication) {
        return Map.of(
                "totalCredits",
                creditService.getBalance(authentication.getName())
        );
    }

    // Everything the Credit System tab shows
    @GetMapping("/summary")
    public CreditService.Summary summary(Authentication authentication) {
        return creditService.summary(authentication.getName());
    }

    // Earned, spent and free accesses, newest first
    @GetMapping("/history")
    public List<CreditService.HistoryItem> history(Authentication authentication) {
        return creditService.history(authentication.getName());
    }
}
