package com.brainora.brainora.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Makes and checks short-lived preview links.
 *
 * A browser cannot send the login header when it plays a video or shows a
 * PDF from a plain link. So a logged-in user first asks for a link, and the
 * link carries a signed token that is valid for one resource and for ten
 * minutes only.
 */
@Service
public class PreviewTokenService {

    private static final long VALID_SECONDS = 600;

    private final byte[] key;

    public PreviewTokenService(@Value("${jwt.secret}") String secret) {
        this.key = ("preview:" + secret).getBytes(StandardCharsets.UTF_8);
    }

    public String create(Long resourceId) {

        long expires = Instant.now().getEpochSecond() + VALID_SECONDS;

        String payload = resourceId + "." + expires;

        return payload + "." + sign(payload);
    }

    public boolean isValid(Long resourceId, String token) {

        if (token == null) {
            return false;
        }

        String[] parts = token.split("\\.");

        if (parts.length != 3) {
            return false;
        }

        try {

            long id = Long.parseLong(parts[0]);
            long expires = Long.parseLong(parts[1]);

            if (id != resourceId
                    || expires < Instant.now().getEpochSecond()) {
                return false;
            }

            String expected = sign(parts[0] + "." + parts[1]);

            return MessageDigest.isEqual(
                    expected.getBytes(StandardCharsets.UTF_8),
                    parts[2].getBytes(StandardCharsets.UTF_8)
            );

        } catch (NumberFormatException exception) {
            return false;
        }
    }

    private String sign(String payload) {

        try {

            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));

            return Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(
                            mac.doFinal(
                                    payload.getBytes(StandardCharsets.UTF_8)
                            )
                    );

        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Cannot sign preview token", exception
            );
        }
    }
}