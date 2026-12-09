package com.brainora.brainora.config;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import com.brainora.brainora.security.JwtAuthFilter;
import com.brainora.brainora.security.JwtUtil;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(
            HttpSecurity http,
            JwtUtil jwtUtil
    ) throws Exception {

        http
            .cors(Customizer.withDefaults())

            .csrf(csrf -> csrf.disable())

            .sessionManagement(session ->
                session.sessionCreationPolicy(
                    SessionCreationPolicy.STATELESS
                )
            )

            .authorizeHttpRequests(auth -> auth
                // Allow async SSE completions and error dispatches after initial JWT auth.
                .dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
                // Spring forwards failed requests to /error. Without this,
                // every real exception is hidden behind a 401.
                .requestMatchers("/error").permitAll()

                .requestMatchers(
                    "/api/auth/login",
                    "/api/auth/login/verify",
                    "/api/auth/register",
                    "/api/auth/register/**",
                    "/api/auth/registration-status",
                    "/api/auth/refresh",
                    "/api/auth/logout",
                    "/api/reminders/email-done",
                    "/api/reminders/email-snooze",
                    "/api/health"
                ).permitAll()

                .requestMatchers("/api/admin/**")
                .hasRole("ADMIN")
                .requestMatchers("/api/resources/*/stream", "/api/media/**").permitAll()
                .anyRequest().authenticated()
            )

            .exceptionHandling(exception ->
                exception.authenticationEntryPoint(
                    new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)
                )
            )

            .addFilterBefore(
                new JwtAuthFilter(jwtUtil),
                UsernamePasswordAuthenticationFilter.class
            );

        return http.build();
    }
}