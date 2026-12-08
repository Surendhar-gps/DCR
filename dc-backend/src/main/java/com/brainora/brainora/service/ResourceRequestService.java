package com.brainora.brainora.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.ResourceRequest;
import com.brainora.brainora.entity.StudyResource;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.ResourceRequestRepository;
import com.brainora.brainora.repository.UserRepository;

/**
 * "Request this resource": when a file is unavailable, a student can ask for
 * it. Every other student gets a notification, so someone who still has the
 * file can upload it again. The requester stays anonymous ("Someone").
 */
@Service
public class ResourceRequestService {

    private final ResourceRequestRepository requestRepository;
    private final UserRepository userRepository;
    private final StudyResourceService resourceService;
    private final NotificationService notificationService;

    public ResourceRequestService(
            ResourceRequestRepository requestRepository,
            UserRepository userRepository,
            StudyResourceService resourceService,
            NotificationService notificationService
    ) {
        this.requestRepository = requestRepository;
        this.userRepository = userRepository;
        this.resourceService = resourceService;
        this.notificationService = notificationService;
    }

    public record Result(long requestCount, String message) {
    }

    @Transactional
    public Result request(Long resourceId, String email) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found"
                ));

        StudyResource resource = resourceService.getResource(resourceId);

        // Only for resources whose file is really missing
        if (resourceService.isFileAvailable(resource)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "This resource is available. You can open it normally."
            );
        }

        if (requestRepository.existsByResourceIdAndRequesterId(resourceId, user.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "You have already requested this resource."
            );
        }

        ResourceRequest request = new ResourceRequest();
        request.setResourceId(resourceId);
        request.setRequesterId(user.getId());
        requestRepository.save(request);

        String subject = resource.getSubject() == null || resource.getSubject().isBlank()
                ? ""
                : " (" + resource.getSubject() + ")";

        notificationService.notifyAllExcept(
                user.getId(),
                "RESOURCE_REQUEST",
                "Someone requested the resource '" + resource.getTitle() + "'"
                        + subject + ", which is currently unavailable. "
                        + "If you have this file, please upload it.",
                resourceId
        );

        return new Result(
                requestRepository.countByResourceId(resourceId),
                "Request sent. All students have been notified."
        );
    }
}
