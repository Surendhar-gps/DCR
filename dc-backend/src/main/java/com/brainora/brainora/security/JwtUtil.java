package com.brainora.brainora.security;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

@Component   // a bean, so other classes (login, the filter) can receive it by injection
public class JwtUtil {

    private final SecretKey key;       // the signing key built from your secret
    private final long expirationMs;   // how long a token stays valid

    // @Value reads a setting from application.properties and passes it in.
    public JwtUtil(@Value("${jwt.secret}") String secret,
                   @Value("${jwt.expiration-ms}") long expirationMs) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    // Called at login: builds a signed token holding the email and role.
    public String generateToken(String email, String role) {
        Date now = new Date();
        return Jwts.builder()
                .subject(email)                                      // who the token belongs to
                .claim("role", role)                                 // extra info: STUDENT or ADMIN
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expirationMs))  // when it stops working
                .signWith(key)                                       // sign with the secret key
                .compact();                                          // produce the final token text
    }

    // Called on later requests: checks the signature and expiry, returns the contents.
    // Throws an exception if the token is fake, changed, or expired.
    public String generateReminderActionToken(Long reminderId, Long userId, String action, long ttlMs) {
        Date now = new Date();
        return Jwts.builder()
                .subject("reminder-action")
                .claim("purpose", "REMINDER_ACTION")
                .claim("reminderId", reminderId)
                .claim("userId", userId)
                .claim("action", action)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + ttlMs))
                .signWith(key)
                .compact();
    }

    public String generateGroupAccessToken(
            String email,
            Long groupId,
            long loginCodeVersion,
            long privacyEpoch,
            long ttlMs
    ) {
        Date now = new Date();
        return Jwts.builder()
                .subject(email)
                .claim("purpose", "GROUP_ACCESS")
                .claim("groupId", groupId)
                .claim("lcv", loginCodeVersion)
                .claim("pe", privacyEpoch)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + ttlMs))
                .signWith(key)
                .compact();
    }

    public Claims parseGroupAccessToken(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        try {
            Claims claims = parseToken(token.trim());
            if (!"GROUP_ACCESS".equals(claims.get("purpose", String.class))) {
                return null;
            }
            return claims;
        } catch (Exception ex) {
            return null;
        }
    }

    public String generateLoginChallengeToken(String email, long ttlMs) {
        Date now = new Date();
        return Jwts.builder()
                .subject(email)
                .claim("purpose", "LOGIN_CHALLENGE")
                .issuedAt(now)
                .expiration(new Date(now.getTime() + ttlMs))
                .signWith(key)
                .compact();
    }

    public String parseLoginChallengeEmail(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        try {
            Claims claims = parseToken(token.trim());
            if (!"LOGIN_CHALLENGE".equals(claims.get("purpose", String.class))) {
                return null;
            }
            String email = claims.getSubject();
            return (email == null || email.isBlank()) ? null : email.trim().toLowerCase();
        } catch (Exception ex) {
            return null;
        }
    }

    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}