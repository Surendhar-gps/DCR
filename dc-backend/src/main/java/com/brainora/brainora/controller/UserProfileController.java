package com.brainora.brainora.controller;

import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.brainora.brainora.entity.UserAvatarData;
import com.brainora.brainora.service.UserProfileService;

@RestController
@RequestMapping("/api/users")
public class UserProfileController {

    public record UpdateProfileRequest(String name, String mobile) {
    }

    private final UserProfileService profileService;

    public UserProfileController(UserProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> me(Authentication authentication) {
        return ResponseEntity.ok(profileService.getProfile(authentication.getName()));
    }

    @PutMapping("/me")
    public ResponseEntity<Map<String, Object>> updateMe(
            @RequestBody UpdateProfileRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(profileService.updateProfile(
                authentication.getName(),
                request.name(),
                request.mobile()
        ));
    }

    @PostMapping("/me/avatar")
    public ResponseEntity<Map<String, Object>> uploadAvatar(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "thumb", required = false) MultipartFile thumb,
            Authentication authentication
    ) {
        return ResponseEntity.ok(profileService.uploadAvatar(authentication.getName(), file, thumb));
    }

    @DeleteMapping("/me/avatar")
    public ResponseEntity<Map<String, Object>> deleteAvatar(Authentication authentication) {
        return ResponseEntity.ok(profileService.deleteAvatar(authentication.getName()));
    }

    @GetMapping("/{userId}/avatar")
    public ResponseEntity<byte[]> getAvatar(@PathVariable Long userId) {
        UserAvatarData avatar = profileService.getAvatarData(userId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(avatar.getContentType()))
                .cacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePrivate())
                .body(avatar.getData());
    }
}
