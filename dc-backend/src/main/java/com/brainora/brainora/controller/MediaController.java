package com.brainora.brainora.controller;

import java.util.concurrent.TimeUnit;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.GroupBannerData;
import com.brainora.brainora.entity.UserAvatarData;
import com.brainora.brainora.repository.GroupBannerRepository;
import com.brainora.brainora.repository.UserAvatarRepository;
import com.brainora.brainora.service.MediaSignatureService;

@RestController
@RequestMapping("/api/media")
public class MediaController {

    private static final CacheControl IMMUTABLE_PUBLIC_CACHE =
            CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable();

    private final GroupBannerRepository bannerRepository;
    private final UserAvatarRepository avatarRepository;
    private final MediaSignatureService signatureService;

    public MediaController(
            GroupBannerRepository bannerRepository,
            UserAvatarRepository avatarRepository,
            MediaSignatureService signatureService
    ) {
        this.bannerRepository = bannerRepository;
        this.avatarRepository = avatarRepository;
        this.signatureService = signatureService;
    }

    @GetMapping("/banners/{groupId}/{variant}")
    public ResponseEntity<byte[]> getBannerVariant(
            @PathVariable Long groupId,
            @PathVariable String variant,
            @RequestParam("v") long version,
            @RequestParam("s") String sig
    ) {
        String cleanVariant = "thumb".equalsIgnoreCase(variant) ? "thumb" : "full";
        if (!signatureService.verifyBanner(groupId, cleanVariant, version, sig)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid media signature");
        }
        GroupBannerData banner = bannerRepository.findById(groupId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Banner not found"));

        boolean wantThumb = "thumb".equals(cleanVariant) && banner.getThumbData() != null && banner.getThumbData().length > 0;
        byte[] bytes = wantThumb ? banner.getThumbData() : banner.getData();
        String contentType = wantThumb && banner.getThumbContentType() != null
                ? banner.getThumbContentType()
                : banner.getContentType();

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .cacheControl(IMMUTABLE_PUBLIC_CACHE)
                .body(bytes);
    }

    @GetMapping("/avatars/{userId}/{size}")
    public ResponseEntity<byte[]> getAvatarSize(
            @PathVariable Long userId,
            @PathVariable int size,
            @RequestParam("v") long version,
            @RequestParam("s") String sig
    ) {
        int cleanSize = size <= 128 ? 96 : 256;
        if (!signatureService.verifyAvatar(userId, cleanSize, version, sig)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid media signature");
        }
        UserAvatarData avatar = avatarRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Avatar not found"));

        boolean wantSmall = cleanSize == 96 && avatar.getThumbData() != null && avatar.getThumbData().length > 0;
        byte[] bytes = wantSmall ? avatar.getThumbData() : avatar.getData();
        String contentType = wantSmall && avatar.getThumbContentType() != null
                ? avatar.getThumbContentType()
                : avatar.getContentType();

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .cacheControl(IMMUTABLE_PUBLIC_CACHE)
                .body(bytes);
    }
}
