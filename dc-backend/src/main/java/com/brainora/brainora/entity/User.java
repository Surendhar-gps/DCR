package com.brainora.brainora.entity;

import jakarta.persistence.Column;   // JPA annotations that map this class to a database table
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity                          // "this class is a database table"
@Table(name = "users")           // table name; "user" is a reserved word in databases, so we use "users"
public class User {

    @Id                                                    // primary key
    @GeneratedValue(strategy = GenerationType.IDENTITY)    // database auto-numbers: 1, 2, 3...
    private Long id;

    private String name;

    @Column(unique = true, nullable = false)   // no two users can share an email
    private String email;

    @Column(nullable = false)
    private String passwordHash;               // we store the HASH, never the real password

    private String campus;

    @Enumerated(EnumType.STRING)               // store "STUDENT" as text, not as a number
    private Role role;

    private int creditBalance = 0;             // new users start with 0 credits

    // JPA needs getters and setters to read and write the fields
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
    public int getCreditBalance() { return creditBalance; }
    public void setCreditBalance(int creditBalance) { this.creditBalance = creditBalance; }
}