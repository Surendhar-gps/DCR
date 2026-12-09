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

    private static final long MAX_AVATAR_BYTES = 5L * 1024L * 1024L;

    private final UserRepository userRepository;
    private final UserAvatarRepository avatarRepository;

    public UserProfileService(UserRepository userRepository, UserAvatarRepository avatarRepository) {
        this.userRepository = userRepository;
        this.avatarRepository = avatarRepository;
    }

    public static String buildAvatarUrl(User user) {
        if (user == null || user.getId() == null || user.getProfileImageContentType() == null
                || user.getProfileImageContentType().isBlank()) {
            return null;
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
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Please choose an image file.");
        }
        if (file.getSize() > MAX_AVATAR_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Profile photo must be 5 MB or smaller.");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unable to read uploaded image.");
        }

        String detectedType = detectSafeImageMimeType(bytes);
        if (detectedType == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only PNG, JPG, and WEBP images are supported.");
        }

        User user = findByEmail(email);
        UserAvatarData avatar = avatarRepository.findById(user.getId()).orElseGet(UserAvatarData::new);
        avatar.setUserId(user.getId());
        avatar.setContentType(detectedType);
        avatar.setData(bytes);
        avatarRepository.save(avatar);

        user.setProfileImageContentType(detectedType);
        user.setProfileImageVersion(user.getProfileImageVersion() + 1L);
        User saved = userRepository.save(user);
        String url = buildAvatarUrl(saved);
        return Map.of("avatarUrl", url == null ? "" : url, "profileImage", url == null ? "" : url);
    }

    @Transactional
    public Map<String, Object> deleteAvatar(String email) {
        User user = findByEmail(email);
        avatarRepository.deleteById(user.getId());
        user.setProfileImageContentType(null);
        user.setProfileImageVersion(user.getProfileImageVersion() + 1L);
        userRepository.save(user);
        return Map.of("avatarUrl", "", "profileImage", "");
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
        String avatarUrl = buildAvatarUrl(user);
        return Map.of(
                "id", user.getId(),
                "name", user.getName() == null ? "" : user.getName(),
                "email", user.getEmail(),
                "role", user.getRole() == null ? "STUDENT" : user.getRole().name(),
                "campus", user.getCampus() == null ? "" : user.getCampus(),
                "mobile", user.getMobile() == null ? "" : user.getMobile(),
                "profileImage", avatarUrl == null ? "" : avatarUrl,
                "avatarUrl", avatarUrl == null ? "" : avatarUrl
        );
    }

    private static String detectSafeImageMimeType(byte[] b) {
        if (b == null || b.length < 12) return null;
        // PNG: 89 50 4E 47
        if ((b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47) {
            return "image/png";
        }
        // JPEG: FF D8 FF
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        // WEBP: RIFF....WEBP
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        return null;
    }
}
