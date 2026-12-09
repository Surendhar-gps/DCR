package com.brainora.brainora.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    @Column(unique = true, nullable = false)
    private String email;

    @Column(nullable = false)
    private String passwordHash;

    private String campus;

    @Enumerated(EnumType.STRING)
    private Role role;

    @Column(unique = true)
    private Integer accountSlot;

    private String loginCodeHash;

    private int loginCodeFailedAttempts = 0;

    private LocalDateTime loginCodeLockedUntil;

    @Column(length = 32)
    private String mobile;

    @Column(length = 80)
    private String profileImageContentType;

    private Long profileImageVersion = 0L;

    @Column(name = "avatar_thumb_url", length = 500)
    private String avatarThumbUrl;

    @Column(name = "avatar_full_url", length = 500)
    private String avatarFullUrl;

    @Column(name = "login_code_version")
    private Long loginCodeVersion = 1L;

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getCampus() { return campus; }
    public void setCampus(String campus) { this.campus = campus; }
    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }
    public Integer getAccountSlot() { return accountSlot; }
    public void setAccountSlot(Integer accountSlot) { this.accountSlot = accountSlot; }
    public String getLoginCodeHash() { return loginCodeHash; }
    public void setLoginCodeHash(String loginCodeHash) { this.loginCodeHash = loginCodeHash; }
    public int getLoginCodeFailedAttempts() { return loginCodeFailedAttempts; }
    public void setLoginCodeFailedAttempts(int loginCodeFailedAttempts) { this.loginCodeFailedAttempts = loginCodeFailedAttempts; }
    public LocalDateTime getLoginCodeLockedUntil() { return loginCodeLockedUntil; }
    public void setLoginCodeLockedUntil(LocalDateTime loginCodeLockedUntil) { this.loginCodeLockedUntil = loginCodeLockedUntil; }
    public String getMobile() { return mobile; }
    public void setMobile(String mobile) { this.mobile = mobile; }
    public String getProfileImageContentType() { return profileImageContentType; }
    public void setProfileImageContentType(String profileImageContentType) { this.profileImageContentType = profileImageContentType; }
    public long getProfileImageVersion() { return profileImageVersion == null ? 0L : profileImageVersion; }
    public void setProfileImageVersion(long profileImageVersion) { this.profileImageVersion = profileImageVersion; }
    public String getAvatarThumbUrl() { return avatarThumbUrl; }
    public void setAvatarThumbUrl(String avatarThumbUrl) { this.avatarThumbUrl = avatarThumbUrl; }
    public String getAvatarFullUrl() { return avatarFullUrl; }
    public void setAvatarFullUrl(String avatarFullUrl) { this.avatarFullUrl = avatarFullUrl; }
    public long getLoginCodeVersion() { return loginCodeVersion == null ? 1L : loginCodeVersion; }
    public void setLoginCodeVersion(long loginCodeVersion) { this.loginCodeVersion = loginCodeVersion; }
}
