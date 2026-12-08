package com.brainora.brainora.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.service.WantedResourceService;

// The path stays under /api/resources so the existing security rules for
// that prefix (login required) apply without any change to SecurityConfig.
@RestController
@RequestMapping("/api/resources")
public class WantedResourceController {

    private final WantedResourceService wantedService;

    public WantedResourceController(WantedResourceService wantedService) {
        this.wantedService = wantedService;
    }

    // "I could not find this resource": notifies every other student
    @PostMapping("/wanted")
    public WantedResourceService.Result create(
            @RequestBody WantedResourceService.Command command,
            Authentication authentication
    ) {
        return wantedService.create(authentication.getName(), command);
    }

    // Spring leaves the "message" of an error reply empty by default, so the
    // page only saw "Conflict" / "Bad Request". Send the real text instead.
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleStatus(ResponseStatusException ex) {

        String message = ex.getReason() != null && !ex.getReason().isBlank()
                ? ex.getReason()
                : "Request failed";

        return ResponseEntity
                .status(ex.getStatusCode())
                .body(Map.of(
                        "status", ex.getStatusCode().value(),
                        "message", message
                ));
    }
}