package com.brainora.brainora.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * A tiny public endpoint. An uptime monitor calls it every few minutes so
 * the free Render server does not go to sleep (a sleeping server is the
 * reason the first preview after a break takes up to a minute).
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    @GetMapping
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("ok");
    }
}