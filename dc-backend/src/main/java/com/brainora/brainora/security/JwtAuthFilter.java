
package com.brainora.brainora.security;

import java.io.IOException;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;

    public JwtAuthFilter(JwtUtil jwtUtil) {
        this.jwtUtil = jwtUtil;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain chain
    ) throws ServletException, IOException {

        String header = request.getHeader("Authorization");

        System.out.println("JWT FILTER: " + request.getRequestURI());
        System.out.println("Authorization header exists: " + (header != null));

        if (header != null && header.startsWith("Bearer ")) {

            String token = header.substring(7).trim();

            try {

                Claims claims = jwtUtil.parseToken(token);

                if (claims.get("purpose", String.class) != null) {
                    throw new IllegalArgumentException("Special-purpose token cannot be used for API auth");
                }

                String email = claims.getSubject();
                String role = claims.get("role", String.class);

                if (email == null || email.isBlank()) {
                    throw new IllegalArgumentException("JWT subject is missing");
                }

                if (role == null || role.isBlank()) {
                    throw new IllegalArgumentException("JWT role is missing");
                }

                String authority = role.startsWith("ROLE_")
                        ? role
                        : "ROLE_" + role;

                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(
                                email,
                                null,
                                List.of(new SimpleGrantedAuthority(authority))
                        );

                SecurityContextHolder.getContext()
                        .setAuthentication(authentication);

                System.out.println("JWT AUTHENTICATED: " + email);
                System.out.println("JWT ROLE: " + authority);

            } catch (JwtException | IllegalArgumentException e) {

                System.err.println("JWT VALIDATION FAILED");
                System.err.println("Error: " + e.getClass().getSimpleName());
                System.err.println("Reason: " + e.getMessage());

                SecurityContextHolder.clearContext();
            }
        }

        chain.doFilter(request, response);
    }
}
