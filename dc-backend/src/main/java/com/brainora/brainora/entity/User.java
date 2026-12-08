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
}
