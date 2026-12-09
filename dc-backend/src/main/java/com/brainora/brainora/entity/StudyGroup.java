package com.brainora.brainora.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "study_groups")
public class StudyGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 140)
    private String name;

    @Column(length = 600)
    private String description;

    @Column(name = "invite_code", nullable = false, unique = true, length = 24)
    private String inviteCode;

    @Column(name = "created_by_id", nullable = false)
    private Long createdById;

    @Column(name = "private_group", nullable = false)
    private boolean privateGroup = false;

    @Column(name = "privacy_epoch")
    private Long privacyEpoch = 1L;

    @Column(name = "banner_seed", length = 64)
    private String bannerSeed;

    @Column(name = "banner_color1", length = 16)
    private String bannerColor1;

    @Column(name = "banner_color2", length = 16)
    private String bannerColor2;

    @Column(name = "banner_pattern", length = 24)
    private String bannerPattern;

    @Column(name = "custom_banner_content_type", length = 80)
    private String customBannerContentType;

    @Column(name = "banner_version")
    private Long bannerVersion = 1L;

    @Column(name = "custom_banner_full_url", length = 500)
    private String customBannerFullUrl;

    @Column(name = "custom_banner_thumb_url", length = 500)
    private String customBannerThumbUrl;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getInviteCode() { return inviteCode; }
    public void setInviteCode(String inviteCode) { this.inviteCode = inviteCode; }
    public Long getCreatedById() { return createdById; }
    public void setCreatedById(Long createdById) { this.createdById = createdById; }
    public boolean isPrivateGroup() { return privateGroup; }
    public void setPrivateGroup(boolean privateGroup) { this.privateGroup = privateGroup; }
    public long getPrivacyEpoch() { return privacyEpoch == null ? 1L : privacyEpoch; }
    public void setPrivacyEpoch(long privacyEpoch) { this.privacyEpoch = privacyEpoch; }
    public String getBannerSeed() { return bannerSeed; }
    public void setBannerSeed(String bannerSeed) { this.bannerSeed = bannerSeed; }
    public String getBannerColor1() { return bannerColor1; }
    public void setBannerColor1(String bannerColor1) { this.bannerColor1 = bannerColor1; }
    public String getBannerColor2() { return bannerColor2; }
    public void setBannerColor2(String bannerColor2) { this.bannerColor2 = bannerColor2; }
    public String getBannerPattern() { return bannerPattern; }
    public void setBannerPattern(String bannerPattern) { this.bannerPattern = bannerPattern; }
    public String getCustomBannerContentType() { return customBannerContentType; }
    public void setCustomBannerContentType(String customBannerContentType) { this.customBannerContentType = customBannerContentType; }
    public long getBannerVersion() { return bannerVersion == null ? 1L : bannerVersion; }
    public void setBannerVersion(long bannerVersion) { this.bannerVersion = bannerVersion; }
    public String getCustomBannerFullUrl() { return customBannerFullUrl; }
    public void setCustomBannerFullUrl(String customBannerFullUrl) { this.customBannerFullUrl = customBannerFullUrl; }
    public String getCustomBannerThumbUrl() { return customBannerThumbUrl; }
    public void setCustomBannerThumbUrl(String customBannerThumbUrl) { this.customBannerThumbUrl = customBannerThumbUrl; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
