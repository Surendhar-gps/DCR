package com.brainora.brainora.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.brainora.brainora.dto.ChangeLoginCodeRequest;
import com.brainora.brainora.dto.LoginRequest;
import com.brainora.brainora.dto.LoginResponse;
import com.brainora.brainora.dto.RegisterRequest;
import com.brainora.brainora.dto.RegisterVerifyRequest;
import com.brainora.brainora.service.UserService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record RefreshRequest(@NotBlank(message = "Refresh token is required") String refreshToken) {
    }

    public record LogoutRequest(String refreshToken) {
    }

    public record UnlockRequest(@NotBlank(message = "Login code is required") String code) {
    }

    public record LoginVerifyRequest(
            @NotBlank(message = "Login challenge is required") String challengeToken,
            @NotBlank(message = "Login code is required") String code
    ) {
    }

    private final UserService userService;

    public AuthController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/registration-status")
    public ResponseEntity<Map<String, Object>> registrationStatus() {
        return ResponseEntity.ok(userService.getRegistrationStatus());
    }

    @PostMapping("/register/start")
    public ResponseEntity<Map<String, Object>> startRegistration(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(userService.startRegistration(request, extractClientIp(httpRequest)));
    }

    @PostMapping("/register/verify")
    public ResponseEntity<LoginResponse> verifyRegistration(
            @Valid @RequestBody RegisterVerifyRequest request,
            HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(userService.verifyRegistration(request, extractClientIp(httpRequest)));
    }

    @PostMapping("/register")
    public ResponseEntity<Void> legacyRegisterBlocked() {
        userService.rejectDirectRegisterBypass();
        return ResponseEntity.badRequest().build();
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(userService.startLogin(request));
    }

    @PostMapping("/login/verify")
    public ResponseEntity<LoginResponse> verifyLogin(@Valid @RequestBody LoginVerifyRequest request) {
        return ResponseEntity.ok(userService.verifyLoginWithCode(request.challengeToken(), request.code()));
    }

    @PostMapping("/refresh")
    public ResponseEntity<LoginResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return ResponseEntity.ok(userService.refreshSession(request.refreshToken()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, Object>> logout(@RequestBody(required = false) LogoutRequest request) {
        userService.logoutSession(request == null ? null : request.refreshToken());
        return ResponseEntity.ok(Map.of("loggedOut", true));
    }

    @PostMapping("/unlock")
    public ResponseEntity<Map<String, Object>> unlock(
            @Valid @RequestBody UnlockRequest request,
            Authentication authentication
    ) {
        userService.verifyLoginCode(authentication.getName(), request.code());
        return ResponseEntity.ok(Map.of("unlocked", true));
    }

    @PostMapping("/change-login-code")
    public ResponseEntity<Map<String, Object>> changeLoginCode(
            @Valid @RequestBody ChangeLoginCodeRequest request,
            Authentication authentication
    ) {
        userService.changeLoginCode(authentication.getName(), request);
        return ResponseEntity.ok(Map.of("updated", true, "message", "Login code updated successfully."));
    }

    private static String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
