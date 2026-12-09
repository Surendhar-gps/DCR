package com.brainora.brainora.service;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class ImageOptimizationService {

    private static final Logger log = LoggerFactory.getLogger(ImageOptimizationService.class);

    public static final long MAX_UPLOAD_BYTES = 5L * 1024 * 1024;
    private static final int FULL_BANNER_MAX_BYTES = 150 * 1024;
    private static final int THUMB_BANNER_MAX_BYTES = 50 * 1024;
    private static final int AVATAR_LARGE_MAX_BYTES = 80 * 1024;
    private static final int AVATAR_SMALL_MAX_BYTES = 30 * 1024;

    public record ProcessedBanner(
            byte[] fullBytes,
            String fullContentType,
            byte[] thumbBytes,
            String thumbContentType,
            String cloudFullUrl,
            String cloudThumbUrl
    ) {
    }

    public record ProcessedAvatar(
            byte[] largeBytes,
            String largeContentType,
            byte[] smallBytes,
            String smallContentType,
            String cloudLargeUrl,
            String cloudSmallUrl
    ) {
    }

    private final String cloudName;
    private final String cloudApiKey;
    private final String cloudApiSecret;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ImageOptimizationService(
            @Value("${app.cloudinary.cloud-name:}") String cloudName,
            @Value("${app.cloudinary.api-key:}") String cloudApiKey,
            @Value("${app.cloudinary.api-secret:}") String cloudApiSecret
    ) {
        this.cloudName = cloudName == null ? "" : cloudName.trim();
        this.cloudApiKey = cloudApiKey == null ? "" : cloudApiKey.trim();
        this.cloudApiSecret = cloudApiSecret == null ? "" : cloudApiSecret.trim();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public boolean isCloudinaryConfigured() {
        return !cloudName.isBlank() && !cloudApiKey.isBlank() && !cloudApiSecret.isBlank();
    }

    public static String detectSafeImageMimeType(byte[] b) {
        if (b == null || b.length < 12) return null;
        if ((b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47) {
            return "image/png";
        }
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    public ProcessedBanner processBanner(Long groupId, byte[] mainBytes, byte[] optionalThumbBytes) {
        if (mainBytes == null || mainBytes.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Please select an image file.");
        }
        if (mainBytes.length > MAX_UPLOAD_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Banner image must not exceed 5 MB.");
        }
        String mime = detectSafeImageMimeType(mainBytes);
        if (mime == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Banner must be a valid PNG, JPG, or WEBP image.");
        }

        String cloudFullUrl = null;
        String cloudThumbUrl = null;
        if (isCloudinaryConfigured()) {
            try {
                CloudUpload cloud = uploadToCloudinary(mainBytes, mime, "doffice/groups/" + groupId + "/banner");
                if (cloud != null) {
                    cloudFullUrl = buildCloudinaryUrl(cloud.publicId(), cloud.version(), "f_auto,q_auto,c_fill,w_1200,h_400");
                    cloudThumbUrl = buildCloudinaryUrl(cloud.publicId(), cloud.version(), "f_auto,q_auto,c_fill,w_480,h_160");
                }
            } catch (Exception ex) {
                log.warn("Cloudinary banner upload failed for groupId={}, falling back to DB storage: {}", groupId, ex.getMessage());
            }
        }

        byte[] fullOut;
        String fullType;
        byte[] thumbOut;
        String thumbType;

        if ("image/webp".equals(mime) && mainBytes.length <= FULL_BANNER_MAX_BYTES) {
            fullOut = mainBytes;
            fullType = "image/webp";
        } else {
            BufferedImage src = readImageRequired(mainBytes);
            fullOut = encodeCoverJpegWithinBudget(src, 1200, 400, 0.80f, FULL_BANNER_MAX_BYTES);
            fullType = "image/jpeg";
        }

        if (optionalThumbBytes != null && optionalThumbBytes.length > 0 && optionalThumbBytes.length <= THUMB_BANNER_MAX_BYTES) {
            String tMime = detectSafeImageMimeType(optionalThumbBytes);
            if ("image/webp".equals(tMime) || "image/jpeg".equals(tMime) || "image/png".equals(tMime)) {
                thumbOut = optionalThumbBytes;
                thumbType = tMime;
            } else {
                BufferedImage src = readImageOrFallback(mainBytes);
                thumbOut = src != null
                        ? encodeCoverJpegWithinBudget(src, 480, 160, 0.78f, THUMB_BANNER_MAX_BYTES)
                        : fullOut;
                thumbType = src != null ? "image/jpeg" : fullType;
            }
        } else {
            BufferedImage src = readImageOrFallback(mainBytes);
            if (src != null) {
                thumbOut = encodeCoverJpegWithinBudget(src, 480, 160, 0.78f, THUMB_BANNER_MAX_BYTES);
                thumbType = "image/jpeg";
            } else {
                thumbOut = fullOut;
                thumbType = fullType;
            }
        }

        return new ProcessedBanner(fullOut, fullType, thumbOut, thumbType, cloudFullUrl, cloudThumbUrl);
    }

    public ProcessedAvatar processAvatar(Long userId, byte[] mainBytes, byte[] optionalSmallBytes) {
        if (mainBytes == null || mainBytes.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Please choose an image file.");
        }
        if (mainBytes.length > MAX_UPLOAD_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Profile photo must be 5 MB or smaller.");
        }
        String mime = detectSafeImageMimeType(mainBytes);
        if (mime == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only PNG, JPG, and WEBP images are supported.");
        }

        String cloudLargeUrl = null;
        String cloudSmallUrl = null;
        if (isCloudinaryConfigured()) {
            try {
                CloudUpload cloud = uploadToCloudinary(mainBytes, mime, "doffice/users/" + userId + "/avatar");
                if (cloud != null) {
                    cloudLargeUrl = buildCloudinaryUrl(cloud.publicId(), cloud.version(), "f_auto,q_auto,c_fill,g_face,w_256,h_256");
                    cloudSmallUrl = buildCloudinaryUrl(cloud.publicId(), cloud.version(), "f_auto,q_auto,c_fill,g_face,w_96,h_96");
                }
            } catch (Exception ex) {
                log.warn("Cloudinary avatar upload failed for userId={}, falling back to DB storage: {}", userId, ex.getMessage());
            }
        }

        byte[] largeOut;
        String largeType;
        byte[] smallOut;
        String smallType;

        if ("image/webp".equals(mime) && mainBytes.length <= AVATAR_LARGE_MAX_BYTES) {
            largeOut = mainBytes;
            largeType = "image/webp";
        } else {
            BufferedImage src = readImageRequired(mainBytes);
            largeOut = encodeCoverJpegWithinBudget(src, 256, 256, 0.82f, AVATAR_LARGE_MAX_BYTES);
            largeType = "image/jpeg";
        }

        if (optionalSmallBytes != null && optionalSmallBytes.length > 0 && optionalSmallBytes.length <= AVATAR_SMALL_MAX_BYTES) {
            String sMime = detectSafeImageMimeType(optionalSmallBytes);
            if ("image/webp".equals(sMime) || "image/jpeg".equals(sMime) || "image/png".equals(sMime)) {
                smallOut = optionalSmallBytes;
                smallType = sMime;
            } else {
                BufferedImage src = readImageOrFallback(mainBytes);
                smallOut = src != null
                        ? encodeCoverJpegWithinBudget(src, 96, 96, 0.80f, AVATAR_SMALL_MAX_BYTES)
                        : largeOut;
                smallType = src != null ? "image/jpeg" : largeType;
            }
        } else {
            BufferedImage src = readImageOrFallback(mainBytes);
            if (src != null) {
                smallOut = encodeCoverJpegWithinBudget(src, 96, 96, 0.80f, AVATAR_SMALL_MAX_BYTES);
                smallType = "image/jpeg";
            } else {
                smallOut = largeOut;
                smallType = largeType;
            }
        }

        return new ProcessedAvatar(largeOut, largeType, smallOut, smallType, cloudLargeUrl, cloudSmallUrl);
    }

    private static BufferedImage readImageRequired(byte[] bytes) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            if (img == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not decode image file.");
            }
            return img;
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid image data.");
        }
    }

    private static BufferedImage readImageOrFallback(byte[] bytes) {
        try {
            return ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException ex) {
            return null;
        }
    }

    private static byte[] encodeCoverJpegWithinBudget(
            BufferedImage src,
            int targetW,
            int targetH,
            float startQuality,
            int maxBytes
    ) {
        BufferedImage resized = resizeCover(src, targetW, targetH);
        float q = startQuality;
        byte[] best = writeJpeg(resized, q);
        while (best.length > maxBytes && q > 0.45f) {
            q -= 0.10f;
            best = writeJpeg(resized, Math.max(0.45f, q));
        }
        return best;
    }

    private static BufferedImage resizeCover(BufferedImage src, int targetW, int targetH) {
        double srcRatio = (double) src.getWidth() / Math.max(1, src.getHeight());
        double dstRatio = (double) targetW / targetH;
        int cropW = src.getWidth();
        int cropH = src.getHeight();
        int cropX = 0;
        int cropY = 0;
        if (srcRatio > dstRatio) {
            cropW = Math.max(1, (int) Math.round(src.getHeight() * dstRatio));
            cropX = Math.max(0, (src.getWidth() - cropW) / 2);
        } else if (srcRatio < dstRatio) {
            cropH = Math.max(1, (int) Math.round(src.getWidth() / dstRatio));
            cropY = Math.max(0, (src.getHeight() - cropH) / 2);
        }

        BufferedImage out = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, targetW, targetH);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(src, 0, 0, targetW, targetH, cropX, cropY, cropX + cropW, cropY + cropH, null);
        g.dispose();
        return out;
    }

    private static byte[] writeJpeg(BufferedImage img, float quality) {
        try {
            Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
            ImageWriter writer = writers.next();
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(baos)) {
                writer.setOutput(out);
                writer.write(null, new IIOImage(img, null, null), param);
            } finally {
                writer.dispose();
            }
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to encode JPEG image", ex);
        }
    }

    private String buildCloudinaryUrl(String publicId, String version, String transforms) {
        String verSeg = (version == null || version.isBlank()) ? "" : "/v" + version;
        return "https://res.cloudinary.com/" + cloudName + "/image/upload/" + transforms + verSeg + "/" + publicId;
    }

    private CloudUpload uploadToCloudinary(byte[] bytes, String mime, String publicId) throws Exception {
        long timestamp = System.currentTimeMillis() / 1000L;
        Map<String, String> params = new TreeMap<>();
        params.put("invalidate", "true");
        params.put("overwrite", "true");
        params.put("public_id", publicId);
        params.put("timestamp", String.valueOf(timestamp));

        StringBuilder sigBase = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (!sigBase.isEmpty()) sigBase.append('&');
            sigBase.append(entry.getKey()).append('=').append(entry.getValue());
        }
        sigBase.append(cloudApiSecret);
        String signature = sha1Hex(sigBase.toString());

        String boundary = "----DOfficeBoundary" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeFormField(body, boundary, "api_key", cloudApiKey);
        writeFormField(body, boundary, "timestamp", String.valueOf(timestamp));
        writeFormField(body, boundary, "public_id", publicId);
        writeFormField(body, boundary, "overwrite", "true");
        writeFormField(body, boundary, "invalidate", "true");
        writeFormField(body, boundary, "signature", signature);
        writeFileField(body, boundary, "file", "upload." + extForMime(mime), mime, bytes);
        body.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("https://api.cloudinary.com/v1_1/" + cloudName + "/image/upload"))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();

        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("Cloudinary HTTP " + resp.statusCode() + ": " + resp.body());
        }
        JsonNode root = objectMapper.readTree(resp.body());
        String pid = root.path("public_id").asText("");
        String ver = root.path("version").asText("");
        return pid.isBlank() ? null : new CloudUpload(pid, ver);
    }

    private static void writeFormField(ByteArrayOutputStream out, String boundary, String name, String value) throws IOException {
        String part = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n";
        out.write(part.getBytes(StandardCharsets.UTF_8));
    }

    private static void writeFileField(ByteArrayOutputStream out, String boundary, String name, String filename, String mime, byte[] bytes) throws IOException {
        String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"; filename=\"" + filename
                + "\"\r\nContent-Type: " + mime + "\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(bytes);
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private static String extForMime(String mime) {
        return switch (mime) {
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> "jpg";
        };
    }

    private static String sha1Hex(String text) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        byte[] digest = md.digest(text.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(String.format("%02x", b & 0xFF));
        }
        return sb.toString();
    }

    private record CloudUpload(String publicId, String version) {
    }
}
