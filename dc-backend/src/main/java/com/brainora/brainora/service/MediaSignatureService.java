package com.brainora.brainora.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class MediaSignatureService {

    private final byte[] keyBytes;

    public MediaSignatureService(@Value("${jwt.secret}") String secret) {
        this.keyBytes = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String signBannerUrl(Long groupId, String variant, long version) {
        String sig = computeHmac("banner:" + groupId + ":" + variant + ":" + version);
        return "/api/media/banners/" + groupId + "/" + variant + "?v=" + version + "&s=" + sig;
    }

    public String signAvatarUrl(Long userId, int size, long version) {
        String sig = computeHmac("avatar:" + userId + ":" + size + ":" + version);
        return "/api/media/avatars/" + userId + "/" + size + "?v=" + version + "&s=" + sig;
    }

    public boolean verifyBanner(Long groupId, String variant, long version, String sig) {
        if (sig == null || sig.isBlank()) return false;
        String expected = computeHmac("banner:" + groupId + ":" + variant + ":" + version);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                sig.trim().getBytes(StandardCharsets.UTF_8)
        );
    }

    public boolean verifyAvatar(Long userId, int size, long version, String sig) {
        if (sig == null || sig.isBlank()) return false;
        String expected = computeHmac("avatar:" + userId + ":" + size + ":" + version);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                sig.trim().getBytes(StandardCharsets.UTF_8)
        );
    }

    private String computeHmac(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(keyBytes, "HmacSHA256"));
            byte[] raw = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
            return encoded.length() > 22 ? encoded.substring(0, 22) : encoded;
        } catch (Exception e) {
            throw new IllegalStateException("Unable to compute media signature", e);
        }
    }
}
