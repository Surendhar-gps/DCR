package com.brainora.brainora.dto;

public class LoginResponse {

    private final String token;
    private final String refreshToken;
    private final String name;
    private final String email;
    private final String role;
    private final String campus;

    public LoginResponse(
            String token,
            String name,
            String email,
            String role,
            String campus) {
        this(token, null, name, email, role, campus);
    }

    public LoginResponse(
            String token,
            String refreshToken,
            String name,
            String email,
            String role,
            String campus) {
        this.token = token;
        this.refreshToken = refreshToken;
        this.name = name;
        this.email = email;
        this.role = role;
        this.campus = campus;
    }

    public String getToken() { return token; }
    public String getRefreshToken() { return refreshToken; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public String getRole() { return role; }
    public String getCampus() { return campus; }
}
