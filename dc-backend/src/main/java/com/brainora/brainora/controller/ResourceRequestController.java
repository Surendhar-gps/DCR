package com.brainora.brainora.controller;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.brainora.brainora.service.ResourceRequestService;

@RestController
@RequestMapping("/api/resources")
public class ResourceRequestController {

    private final ResourceRequestService requestService;

    public ResourceRequestController(ResourceRequestService requestService) {
        this.requestService = requestService;
    }

    // "Request this resource": notifies every other student
    @PostMapping("/{id}/request")
    public ResourceRequestService.Result request(
            @PathVariable Long id,
            Authentication authentication
    ) {
        return requestService.request(id, authentication.getName());
    }
}
