package com.brainora.brainora.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.brainora.brainora.entity.GroupBannerData;
import com.brainora.brainora.entity.UserAvatarData;
import com.brainora.brainora.repository.GroupBannerRepository;
import com.brainora.brainora.repository.StudyGroupRepository;
import com.brainora.brainora.repository.UserAvatarRepository;
import com.brainora.brainora.repository.UserRepository;

@Component
public class MediaMigrationRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MediaMigrationRunner.class);

    private final GroupBannerRepository bannerRepository;
    private final StudyGroupRepository groupRepository;
    private final UserAvatarRepository avatarRepository;
    private final UserRepository userRepository;
    private final ImageOptimizationService imageOptimizationService;

    public MediaMigrationRunner(
            GroupBannerRepository bannerRepository,
            StudyGroupRepository groupRepository,
            UserAvatarRepository avatarRepository,
            UserRepository userRepository,
            ImageOptimizationService imageOptimizationService
    ) {
        this.bannerRepository = bannerRepository;
        this.groupRepository = groupRepository;
        this.avatarRepository = avatarRepository;
        this.userRepository = userRepository;
        this.imageOptimizationService = imageOptimizationService;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int migratedBanners = 0;
        for (GroupBannerData banner : bannerRepository.findAll()) {
            boolean needsThumb = banner.getThumbData() == null || banner.getThumbData().length == 0;
            boolean oversizedFull = banner.getData() != null && banner.getData().length > 155 * 1024;
            if (!needsThumb && !oversizedFull) continue;

            try {
                ImageOptimizationService.ProcessedBanner processed =
                        imageOptimizationService.processBanner(banner.getGroupId(), banner.getData(), null);
                banner.setData(processed.fullBytes());
                banner.setContentType(processed.fullContentType());
                banner.setThumbData(processed.thumbBytes());
                banner.setThumbContentType(processed.thumbContentType());
                long nextVer = banner.getVersion() + 1L;
                banner.setVersion(nextVer);
                bannerRepository.save(banner);

                groupRepository.findById(banner.getGroupId()).ifPresent(g -> {
                    g.setCustomBannerContentType(processed.fullContentType());
                    g.setBannerVersion(nextVer);
                    g.setCustomBannerFullUrl(processed.cloudFullUrl());
                    g.setCustomBannerThumbUrl(processed.cloudThumbUrl());
                    groupRepository.save(g);
                });
                migratedBanners++;
            } catch (Exception ex) {
                log.warn("Could not migrate group banner groupId={}: {}", banner.getGroupId(), ex.getMessage());
            }
        }

        int migratedAvatars = 0;
        for (UserAvatarData avatar : avatarRepository.findAll()) {
            boolean needsThumb = avatar.getThumbData() == null || avatar.getThumbData().length == 0;
            boolean oversized = avatar.getData() != null && avatar.getData().length > 85 * 1024;
            if (!needsThumb && !oversized) continue;

            try {
                ImageOptimizationService.ProcessedAvatar processed =
                        imageOptimizationService.processAvatar(avatar.getUserId(), avatar.getData(), null);
                avatar.setData(processed.largeBytes());
                avatar.setContentType(processed.largeContentType());
                avatar.setThumbData(processed.smallBytes());
                avatar.setThumbContentType(processed.smallContentType());
                avatarRepository.save(avatar);

                userRepository.findById(avatar.getUserId()).ifPresent(u -> {
                    u.setProfileImageContentType(processed.largeContentType());
                    u.setProfileImageVersion(u.getProfileImageVersion() + 1L);
                    u.setAvatarFullUrl(processed.cloudLargeUrl());
                    u.setAvatarThumbUrl(processed.cloudSmallUrl());
                    userRepository.save(u);
                });
                migratedAvatars++;
            } catch (Exception ex) {
                log.warn("Could not migrate avatar userId={}: {}", avatar.getUserId(), ex.getMessage());
            }
        }

        if (migratedBanners > 0 || migratedAvatars > 0) {
            log.info("Media migration optimized {} banner(s) and {} avatar(s).", migratedBanners, migratedAvatars);
        }
    }
}
