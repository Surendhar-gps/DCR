package com.brainora.brainora.service;

import java.io.IOException;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.User;
import com.brainora.brainora.entity.UserAvatarData;
import com.brainora.brainora.repository.UserAvatarRepository;
import com.brainora.brainora.repository.UserRepository;

@Service
public class UserProfileService {

    private static MediaSignatureService staticSignatureService;

    private final UserRepository userRepository;
    private final UserAvatarRepository avatarRepository;
    private final ImageOptimizationService imageOptimizationService;
    private final MediaSignatureService signatureService;

    public UserProfileService(
            UserRepository userRepository,
            UserAvatarRepository avatarRepository,
            ImageOptimizationService imageOptimizationService,
            MediaSignatureService signatureService
    ) {
        this.userRepository = userRepository;
        this.avatarRepository = avatarRepository;
        this.imageOptimizationService = imageOptimizationService;
        this.signatureService = signatureService;
        staticSignatureService = signatureService;
    }

    public static String buildAvatarUrl(User user) {
        return buildAvatarUrl(user, 96);
    }

    public static String buildAvatarLargeUrl(User user) {
        return buildAvatarUrl(user, 256);
    }

    public static String buildAvatarUrl(User user, int size) {
        if (user == null || user.getId() == null) {
            return null;
        }
        if (size <= 128 && user.getAvatarThumbUrl() != null && !user.getAvatarThumbUrl().isBlank()) {
            return user.getAvatarThumbUrl();
        }
        if (size > 128 && user.getAvatarFullUrl() != null && !user.getAvatarFullUrl().isBlank()) {
            return user.getAvatarFullUrl();
        }
        if (user.getProfileImageContentType() == null || user.getProfileImageContentType().isBlank()) {
            return null;
        }
        if (staticSignatureService != null) {
            return staticSignatureService.signAvatarUrl(user.getId(), size <= 128 ? 96 : 256, user.getProfileImageVersion());
        }
        return "/api/users/" + user.getId() + "/avatar?v=" + user.getProfileImageVersion();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getProfile(String email) {
        User user = findByEmail(email);
        return toProfileMap(user);
    }

    @Transactional
    public Map<String, Object> updateProfile(String email, String name, String mobile) {
        User user = findByEmail(email);
        if (name != null && !name.trim().isEmpty()) {
            user.setName(name.trim().substring(0, Math.min(80, name.trim().length())));
        }
        if (mobile != null) {
            String clean = mobile.trim();
            if (!clean.isEmpty() && !clean.matches("^[0-9+()\\-\\s]{7,16}$")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid mobile number.");
            }
            user.setMobile(clean.isEmpty() ? null : clean);
        }
        User saved = userRepository.save(user);
        return toProfileMap(saved);
    }

    @Transactional
    public Map<String, Object> uploadAvatar(String email, MultipartFile file) {
        return uploadAvatar(email, file, null);
    }

    @Transactional
    public Map<String, Object> uploadAvatar(String email, MultipartFile file, MultipartFile thumbFile) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Please choose an image file.");
        }
        if (file.getSize() > ImageOptimizationService.MAX_UPLOAD_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Profile photo must be 5 MB or smaller.");
        }

        byte[] bytes;
        byte[] thumbBytes = null;
        try {
            bytes = file.getBytes();
            if (thumbFile != null && !thumbFile.isEmpty()) {
                thumbBytes = thumbFile.getBytes();
            }
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unable to read uploaded image.");
        }

        User user = findByEmail(email);
        ImageOptimizationService.ProcessedAvatar processed =
                imageOptimizationService.processAvatar(user.getId(), bytes, thumbBytes);

        UserAvatarData avatar = avatarRepository.findById(user.getId()).orElseGet(UserAvatarData::new);
        avatar.setUserId(user.getId());
        avatar.setContentType(processed.largeContentType());
        avatar.setData(processed.largeBytes());
        avatar.setThumbContentType(processed.smallContentType());
        avatar.setThumbData(processed.smallBytes());
        avatarRepository.save(avatar);

        user.setProfileImageContentType(processed.largeContentType());
        user.setProfileImageVersion(user.getProfileImageVersion() + 1L);
        user.setAvatarFullUrl(processed.cloudLargeUrl());
        user.setAvatarThumbUrl(processed.cloudSmallUrl());
        User saved = userRepository.save(user);

        String smallUrl = buildAvatarUrl(saved, 96);
        String largeUrl = buildAvatarUrl(saved, 256);
        return Map.of(
                "avatarUrl", smallUrl == null ? "" : smallUrl,
                "avatarLargeUrl", largeUrl == null ? "" : largeUrl,
                "profileImage", smallUrl == null ? "" : smallUrl,
                "avatarVersion", saved.getProfileImageVersion()
        );
    }

    @Transactional
    public Map<String, Object> deleteAvatar(String email) {
        User user = findByEmail(email);
        avatarRepository.deleteById(user.getId());
        user.setProfileImageContentType(null);
        user.setAvatarFullUrl(null);
        user.setAvatarThumbUrl(null);
        user.setProfileImageVersion(user.getProfileImageVersion() + 1L);
        userRepository.save(user);
        return Map.of("avatarUrl", "", "avatarLargeUrl", "", "profileImage", "", "avatarVersion", user.getProfileImageVersion());
    }

    @Transactional(readOnly = true)
    public UserAvatarData getAvatarData(Long userId) {
        return avatarRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Avatar not found"));
    }

    private User findByEmail(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private static Map<String, Object> toProfileMap(User user) {
        String avatarUrl = buildAvatarUrl(user, 96);
        String avatarLargeUrl = buildAvatarUrl(user, 256);
        return Map.of(
                "id", user.getId(),
                "name", user.getName() == null ? "" : user.getName(),
                "email", user.getEmail(),
                "role", user.getRole() == null ? "STUDENT" : user.getRole().name(),
                "campus", user.getCampus() == null ? "" : user.getCampus(),
                "mobile", user.getMobile() == null ? "" : user.getMobile(),
                "profileImage", avatarUrl == null ? "" : avatarUrl,
                "avatarUrl", avatarUrl == null ? "" : avatarUrl,
                "avatarLargeUrl", avatarLargeUrl == null ? "" : avatarLargeUrl,
                "avatarVersion", user.getProfileImageVersion()
        );
    }
}
