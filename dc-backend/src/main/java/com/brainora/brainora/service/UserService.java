package com.brainora.brainora.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.dto.ChangeLoginCodeRequest;
import com.brainora.brainora.dto.LoginRequest;
import com.brainora.brainora.dto.LoginResponse;
import com.brainora.brainora.dto.RegisterRequest;
import com.brainora.brainora.dto.RegisterVerifyRequest;
import com.brainora.brainora.entity.PendingRegistration;
import com.brainora.brainora.entity.RefreshToken;
import com.brainora.brainora.entity.RegistrationLockout;
import com.brainora.brainora.entity.Role;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.PendingRegistrationRepository;
import com.brainora.brainora.repository.RefreshTokenRepository;
import com.brainora.brainora.repository.RegistrationLockoutRepository;
import com.brainora.brainora.repository.UserRepository;
import com.brainora.brainora.security.JwtUtil;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@Service
public class UserService {

    public static final String REGISTRATION_CLOSED_MESSAGE =
            "Registration is closed. This app is limited to two users.";
    public static final String INVALID_VERIFICATION_CODE_MESSAGE = "Invalid verification code";

    private static final int MAX_CODE_WRONG_ATTEMPTS = 5;
    private static final int LOCKOUT_MINUTES = 15;
    private static final int PENDING_TTL_MINUTES = 30;
    private static final long REGISTRATION_ADVISORY_LOCK_KEY = 881102L;

    private final UserRepository userRepository;
    private final PendingRegistrationRepository pendingRepository;
    private final RegistrationLockoutRepository lockoutRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final TransactionTemplate txTemplate;
    private final TransactionTemplate requiresNewTxTemplate;
    private final SecureRandom secureRandom = new SecureRandom();

    @PersistenceContext
    private EntityManager entityManager;

    @Value("${app.auth.max-users:2}")
    private int maxUsers;

    @Value("${app.auth.registration-code:88110}")
    private String registrationCode;

    @Value("${app.auth.default-login-code:88110}")
    private String defaultLoginCode;

    @Value("${app.auth.refresh-expiration-days:180}")
    private int refreshExpirationDays;

    public UserService(
            UserRepository userRepository,
            PendingRegistrationRepository pendingRepository,
            RegistrationLockoutRepository lockoutRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil,
            PlatformTransactionManager transactionManager
    ) {
        this.userRepository = userRepository;
        this.pendingRepository = pendingRepository;
        this.lockoutRepository = lockoutRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.txTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTxTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTxTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Map<String, Object> getRegistrationStatus() {
        boolean open = userRepository.count() < maxUsers;
        return open
                ? Map.of("open", true, "message", "")
                : Map.of("open", false, "message", REGISTRATION_CLOSED_MESSAGE);
    }

    public Map<String, Object> startRegistration(RegisterRequest request, String clientIp) {
        String email = request.getEmail().trim().toLowerCase();
        checkRegistrationLockout(email, clientIp);

        PendingRegistration saved = txTemplate.execute(status -> {
            acquireRegistrationLock();
            if (userRepository.count() >= maxUsers) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, REGISTRATION_CLOSED_MESSAGE);
            }
            if (userRepository.existsByEmail(email)) {
                throw new IllegalArgumentException("Email already registered");
            }

            pendingRepository.deleteByEmail(email);
            pendingRepository.flush();

            PendingRegistration pending = new PendingRegistration();
            pending.setPendingId(UUID.randomUUID().toString());
            pending.setName(request.getName().trim());
            pending.setEmail(email);
            pending.setPasswordHash(passwordEncoder.encode(request.getPassword()));
            pending.setCampus(request.getCampus().trim());
            pending.setSubmissionCount(0);
            LocalDateTime now = LocalDateTime.now();
            pending.setCreatedAt(now);
            pending.setExpiresAt(now.plusMinutes(PENDING_TTL_MINUTES));
            return pendingRepository.save(pending);
        });

        return Map.of(
                "pendingId", saved.getPendingId(),
                "email", saved.getEmail(),
                "requiresVerification", true
        );
    }

    public LoginResponse verifyRegistration(RegisterVerifyRequest request, String clientIp) {
        if (userRepository.count() >= maxUsers) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, REGISTRATION_CLOSED_MESSAGE);
        }
        String pendingId = request.getPendingId().trim();
        String submittedCode = request.getCode() == null ? "" : request.getCode().trim();

        PendingRegistration pending = pendingRepository.findById(pendingId)
                .orElseThrow(() -> new IllegalArgumentException("Verification session not found or expired. Please start registration again."));

        String email = pending.getEmail();
        checkRegistrationLockout(email, clientIp);

        LocalDateTime now = LocalDateTime.now();
        if (pending.getExpiresAt().isBefore(now)) {
            txTemplate.executeWithoutResult(s -> pendingRepository.deleteById(pendingId));
            throw new IllegalArgumentException("Verification session expired. Please register again.");
        }

        // Enforce 2-user limit even before validating the code
        if (userRepository.count() >= maxUsers) {
            txTemplate.executeWithoutResult(s -> pendingRepository.deleteById(pendingId));
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, REGISTRATION_CLOSED_MESSAGE);
        }

        boolean codeMatches = constantTimeCodeEquals(submittedCode, registrationCode);

        // Persist the attempt counter in its own committed transaction so refreshing or throwing cannot skip step 1.
        int attemptNumber = txTemplate.execute(status -> {
            PendingRegistration lockedPending = pendingRepository.findById(pendingId)
                    .orElseThrow(() -> new IllegalArgumentException("Verification session expired. Please register again."));
            int nextCount = lockedPending.getSubmissionCount() + 1;
            lockedPending.setSubmissionCount(nextCount);
            pendingRepository.save(lockedPending);
            return nextCount;
        });

        if (!codeMatches) {
            int remainingLockMinutes = recordWrongRegistrationAttempt(email, clientIp);
            if (remainingLockMinutes > 0) {
                throw new ResponseStatusException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "Too many incorrect verification attempts. Please wait " + remainingLockMinutes + " minutes before trying again."
                );
            }
            throw new IllegalArgumentException(INVALID_VERIFICATION_CODE_MESSAGE);
        }

        // First submission ALWAYS fails even when the code matches.
        if (attemptNumber == 1) {
            throw new IllegalArgumentException(INVALID_VERIFICATION_CODE_MESSAGE);
        }

        return txTemplate.execute(status -> {
            acquireRegistrationLock();
            if (userRepository.count() >= maxUsers) {
                pendingRepository.deleteById(pendingId);
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, REGISTRATION_CLOSED_MESSAGE);
            }
            if (userRepository.existsByEmail(email)) {
                pendingRepository.deleteById(pendingId);
                throw new IllegalArgumentException("Email already registered");
            }

            User user = new User();
            user.setName(pending.getName());
            user.setEmail(pending.getEmail());
            user.setPasswordHash(pending.getPasswordHash());
            user.setCampus(pending.getCampus());
            user.setRole(Role.STUDENT);
            user.setAccountSlot(allocateAccountSlot());
            user.setLoginCodeHash(passwordEncoder.encode(defaultLoginCode.trim()));
            user.setLoginCodeFailedAttempts(0);

            User savedUser = userRepository.save(user);
            pendingRepository.deleteById(pendingId);
            clearRegistrationLockouts(email, clientIp);
            return issueSessionTokens(savedUser);
        });
    }

    public void rejectDirectRegisterBypass() {
        txTemplate.executeWithoutResult(s -> {
            acquireRegistrationLock();
            if (userRepository.count() >= maxUsers) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, REGISTRATION_CLOSED_MESSAGE);
            }
        });
        throw new IllegalArgumentException("Verification code step is required to complete registration.");
    }

    public Map<String, Object> startLogin(LoginRequest request) {
        String email = request.getEmail().trim().toLowerCase();

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BadCredentialsException("Invalid email or password"));

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid email or password");
        }

        String challengeToken = jwtUtil.generateLoginChallengeToken(user.getEmail(), 5 * 60 * 1000L);
        return Map.of(
                "requiresCode", true,
                "challengeToken", challengeToken,
                "name", user.getName() != null ? user.getName() : "",
                "email", user.getEmail()
        );
    }

    public LoginResponse verifyLoginWithCode(String challengeToken, String code) {
        String email = jwtUtil.parseLoginChallengeEmail(challengeToken);
        if (email == null) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Login session expired. Please enter your email and password again."
            );
        }

        verifyLoginCode(email, code);

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BadCredentialsException("Invalid email or password"));
        return txTemplate.execute(s -> issueSessionTokens(user));
    }

    public LoginResponse login(LoginRequest request) {
        String email = request.getEmail().trim().toLowerCase();

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BadCredentialsException("Invalid email or password"));

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid email or password");
        }

        return txTemplate.execute(s -> issueSessionTokens(user));
    }

    public LoginResponse refreshSession(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new BadCredentialsException("Session expired. Please log in again.");
        }
        String hash = sha256Hex(rawRefreshToken.trim());

        return txTemplate.execute(status -> {
            RefreshToken tokenEntity = refreshTokenRepository.findByTokenHash(hash)
                    .orElseThrow(() -> new BadCredentialsException("Session expired. Please log in again."));

            LocalDateTime now = LocalDateTime.now();
            if (tokenEntity.isRevoked() || tokenEntity.getExpiresAt().isBefore(now)) {
                throw new BadCredentialsException("Session expired. Please log in again.");
            }

            tokenEntity.setLastUsedAt(now);
            tokenEntity.setExpiresAt(now.plusDays(refreshExpirationDays));
            refreshTokenRepository.save(tokenEntity);

            User user = tokenEntity.getUser();
            String accessToken = jwtUtil.generateToken(user.getEmail(), user.getRole().name());
            return new LoginResponse(
                    accessToken,
                    rawRefreshToken.trim(),
                    user.getName(),
                    user.getEmail(),
                    user.getRole().name(),
                    user.getCampus(),
                    user.getMobile(),
                    UserProfileService.buildAvatarUrl(user)
            );
        });
    }

    public void logoutSession(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        String hash = sha256Hex(rawRefreshToken.trim());
        txTemplate.executeWithoutResult(status ->
                refreshTokenRepository.findByTokenHash(hash).ifPresent(rt -> {
                    rt.setRevoked(true);
                    refreshTokenRepository.save(rt);
                })
        );
    }

    public void verifyLoginCode(String userEmail, String code) {
        String submitted = code == null ? "" : code.trim();
        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        LocalDateTime now = LocalDateTime.now();
        if (user.getLoginCodeLockedUntil() != null && user.getLoginCodeLockedUntil().isAfter(now)) {
            long mins = Math.max(1, Duration.between(now, user.getLoginCodeLockedUntil()).toMinutes() + 1);
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too many incorrect login code attempts. Wait " + mins + " minute(s)."
            );
        }

        String storedHash = user.getLoginCodeHash();
        if (storedHash == null || storedHash.isBlank()) {
            // Backfill existing pre-upgrade accounts securely with hashed default code if any exist
            storedHash = passwordEncoder.encode(defaultLoginCode.trim());
            final String finalHash = storedHash;
            txTemplate.executeWithoutResult(s -> {
                User u = userRepository.findByEmail(userEmail).orElseThrow();
                u.setLoginCodeHash(finalHash);
                userRepository.save(u);
            });
        }

        if (!passwordEncoder.matches(submitted, storedHash)) {
            int failedCount = requiresNewTxTemplate.execute(s -> {
                User u = userRepository.findByEmail(userEmail).orElseThrow();
                int failed = u.getLoginCodeFailedAttempts() + 1;
                u.setLoginCodeFailedAttempts(failed);
                if (failed >= MAX_CODE_WRONG_ATTEMPTS) {
                    u.setLoginCodeLockedUntil(LocalDateTime.now().plusMinutes(LOCKOUT_MINUTES));
                }
                userRepository.save(u);
                return failed;
            });
            int remaining = Math.max(0, MAX_CODE_WRONG_ATTEMPTS - failedCount);
            if (remaining <= 0) {
                throw new ResponseStatusException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "Too many incorrect login code attempts. Wait " + LOCKOUT_MINUTES + " minutes."
                );
            }
            throw new BadCredentialsException(
                    "Incorrect code. " + remaining + " attempt" + (remaining == 1 ? "" : "s") + " left."
            );
        }

        requiresNewTxTemplate.executeWithoutResult(s -> {
            User u = userRepository.findByEmail(userEmail).orElseThrow();
            if (u.getLoginCodeFailedAttempts() > 0 || u.getLoginCodeLockedUntil() != null) {
                u.setLoginCodeFailedAttempts(0);
                u.setLoginCodeLockedUntil(null);
                userRepository.save(u);
            }
        });
    }

    public void changeLoginCode(String userEmail, ChangeLoginCodeRequest request) {
        String currentCode = request.getCurrentCode().trim();
        String newCode = request.getNewCode().trim();
        String confirm = request.getConfirmNewCode().trim();

        if (!newCode.matches("^[0-9]{4,8}$")) {
            throw new IllegalArgumentException("Login code must be 4 to 8 digits.");
        }
        if (!newCode.equals(confirm)) {
            throw new IllegalArgumentException("New login codes do not match.");
        }

        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        LocalDateTime now = LocalDateTime.now();
        if (user.getLoginCodeLockedUntil() != null && user.getLoginCodeLockedUntil().isAfter(now)) {
            long mins = Math.max(1, Duration.between(now, user.getLoginCodeLockedUntil()).toMinutes() + 1);
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too many incorrect attempts. Try again in " + mins + " minute(s)."
            );
        }

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new BadCredentialsException("Account password is incorrect.");
        }

        String storedHash = user.getLoginCodeHash();
        if (storedHash == null || !passwordEncoder.matches(currentCode, storedHash)) {
            requiresNewTxTemplate.executeWithoutResult(s -> {
                User u = userRepository.findByEmail(userEmail).orElseThrow();
                int failed = u.getLoginCodeFailedAttempts() + 1;
                u.setLoginCodeFailedAttempts(failed);
                if (failed >= MAX_CODE_WRONG_ATTEMPTS) {
                    u.setLoginCodeLockedUntil(LocalDateTime.now().plusMinutes(LOCKOUT_MINUTES));
                }
                userRepository.save(u);
            });
            throw new BadCredentialsException("Current login code is incorrect.");
        }

        txTemplate.executeWithoutResult(s -> {
            User u = userRepository.findByEmail(userEmail).orElseThrow();
            u.setLoginCodeHash(passwordEncoder.encode(newCode));
            u.setLoginCodeFailedAttempts(0);
            u.setLoginCodeLockedUntil(null);
            u.setLoginCodeVersion(u.getLoginCodeVersion() + 1L);
            userRepository.save(u);
        });
    }

    private LoginResponse issueSessionTokens(User user) {
        String accessToken = jwtUtil.generateToken(user.getEmail(), user.getRole().name());
        String rawRefreshToken = generateRandomToken();

        RefreshToken entity = new RefreshToken();
        entity.setUser(user);
        entity.setTokenHash(sha256Hex(rawRefreshToken));
        LocalDateTime now = LocalDateTime.now();
        entity.setCreatedAt(now);
        entity.setLastUsedAt(now);
        entity.setExpiresAt(now.plusDays(refreshExpirationDays));
        entity.setRevoked(false);
        refreshTokenRepository.save(entity);

        return new LoginResponse(
                accessToken,
                rawRefreshToken,
                user.getName(),
                user.getEmail(),
                user.getRole().name(),
                user.getCampus(),
                user.getMobile(),
                UserProfileService.buildAvatarUrl(user)
        );
    }

    private void acquireRegistrationLock() {
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(" + REGISTRATION_ADVISORY_LOCK_KEY + ")")
                .getSingleResult();
    }

    private int allocateAccountSlot() {
        List<User> all = userRepository.findAll();
        Set<Integer> used = all.stream()
                .map(User::getAccountSlot)
                .filter(slot -> slot != null && slot > 0)
                .collect(Collectors.toSet());
        for (int slot = 1; slot <= maxUsers; slot++) {
            if (!used.contains(slot)) {
                return slot;
            }
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, REGISTRATION_CLOSED_MESSAGE);
    }

    private void checkRegistrationLockout(String email, String clientIp) {
        LocalDateTime now = LocalDateTime.now();
        for (String key : lockoutKeys(email, clientIp)) {
            RegistrationLockout lock = lockoutRepository.findById(key).orElse(null);
            if (lock != null && lock.getLockedUntil() != null && lock.getLockedUntil().isAfter(now)) {
                long mins = Math.max(1, Duration.between(now, lock.getLockedUntil()).toMinutes() + 1);
                throw new ResponseStatusException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "Too many incorrect verification attempts. Please wait " + mins + " minute(s) before trying again."
                );
            }
        }
    }

    private int recordWrongRegistrationAttempt(String email, String clientIp) {
        return txTemplate.execute(status -> {
            LocalDateTime now = LocalDateTime.now();
            int lockMinutes = 0;
            for (String key : lockoutKeys(email, clientIp)) {
                RegistrationLockout lock = lockoutRepository.findById(key).orElseGet(() -> {
                    RegistrationLockout fresh = new RegistrationLockout();
                    fresh.setLockKey(key);
                    return fresh;
                });
                int nextFailed = lock.getFailedAttempts() + 1;
                lock.setFailedAttempts(nextFailed);
                lock.setUpdatedAt(now);
                if (nextFailed >= MAX_CODE_WRONG_ATTEMPTS) {
                    lock.setLockedUntil(now.plusMinutes(LOCKOUT_MINUTES));
                    lockMinutes = LOCKOUT_MINUTES;
                }
                lockoutRepository.save(lock);
            }
            return lockMinutes;
        });
    }

    private void clearRegistrationLockouts(String email, String clientIp) {
        for (String key : lockoutKeys(email, clientIp)) {
            lockoutRepository.deleteById(key);
        }
    }

    private List<String> lockoutKeys(String email, String clientIp) {
        String cleanIp = (clientIp == null || clientIp.isBlank()) ? "unknown" : clientIp.trim();
        return List.of("email:" + email, "ip:" + cleanIp);
    }

    private String generateRandomToken() {
        byte[] buf = new byte[48];
        secureRandom.nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    private static boolean constantTimeCodeEquals(String a, String b) {
        return MessageDigest.isEqual(sha256Bytes(a), sha256Bytes(b));
    }

    private static byte[] sha256Bytes(String value) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static String sha256Hex(String value) {
        return HexFormat.of().formatHex(sha256Bytes(value));
    }
}
