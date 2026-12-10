package com.brainora.brainora.config;

import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Lets the deployed frontend call this backend from the browser.
 *
 * Allowed origins come from the CORS_ORIGINS environment variable
 * (comma separated), for example:
 *   https://brainora.vercel.app,http://localhost:5173
 *
 * IMPORTANT: if you already have a CORS config or @CrossOrigin
 * annotations, delete them so only this one is used.
 */
@Configuration
public class CorsConfig {

    @Value("${app.cors.allowed-origins:http://localhost:5173}")
    private String allowedOrigins;

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration config = new CorsConfiguration();

        config.setAllowedOriginPatterns(
                Arrays.stream(allowedOrigins.split(","))
                        .map(String::trim)
                        .map(origin -> origin.replaceAll("/+$", ""))
                        .filter(origin -> !origin.isEmpty())
                        .toList()
        );

        config.setAllowedMethods(
                List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
        );

        config.setAllowedHeaders(List.of("*"));
        config.setExposedHeaders(List.of(
                "X-Refreshed-Group-Token",
                "X-Original-Size",
                "X-Compressed-Size",
                "X-Saved-Percent",
                "X-Images-Optimized",
                "X-Already-Optimized"
        ));

        // JWT is sent in the Authorization header, not in cookies.
        config.setAllowCredentials(false);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", config);

        return source;
    }
}