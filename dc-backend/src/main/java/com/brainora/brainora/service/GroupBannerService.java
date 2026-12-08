package com.brainora.brainora.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;

import com.brainora.brainora.entity.StudyGroup;

@Service
public class GroupBannerService {

    public record BannerSpec(
            String seed,
            String color1,
            String color2,
            String pattern
    ) {
    }

    private record Palette(String name, String c1, String c2) {
    }

    private static final List<Palette> PALETTES = List.of(
            new Palette("blue", "#1d4ed8", "#38bdf8"),
            new Palette("indigo", "#4338ca", "#60a5fa"),
            new Palette("teal", "#0f766e", "#2dd4bf"),
            new Palette("emerald", "#047857", "#34d399"),
            new Palette("purple", "#6d28d9", "#a78bfa"),
            new Palette("rose", "#be123c", "#fb7185"),
            new Palette("amber", "#b45309", "#fbbf24"),
            new Palette("slate", "#1e293b", "#64748b"),
            new Palette("cyan", "#0369a1", "#22d3ee"),
            new Palette("violet", "#5b21b6", "#c084fc")
    );

    private static final List<String> PATTERNS = List.of(
            "dots",
            "grid",
            "waves",
            "rings",
            "diagonal"
    );

    public BannerSpec generateSpec(String groupName, String colorHint) {
        String source = (groupName == null ? "D-Office Group" : groupName.trim())
                + "|" + (colorHint == null ? "" : colorHint.trim().toLowerCase(Locale.ROOT));
        int hash = stableHash(source);

        Palette chosen = pickPalette(colorHint, hash);
        String pattern = PATTERNS.get(Math.floorMod(hash >>> 8, PATTERNS.size()));
        String seed = Integer.toHexString(Math.abs(hash == Integer.MIN_VALUE ? 42 : hash));

        return new BannerSpec(seed, chosen.c1(), chosen.c2(), pattern);
    }

    public void ensureBannerPopulated(StudyGroup group, String colorHint) {
        boolean hasAll = group.getBannerColor1() != null
                && !group.getBannerColor1().isBlank()
                && group.getBannerColor2() != null
                && !group.getBannerColor2().isBlank()
                && group.getBannerPattern() != null
                && !group.getBannerPattern().isBlank();
        if (hasAll && (colorHint == null || colorHint.isBlank())) {
            return;
        }
        String seedInput = (group.getId() != null ? group.getId() + "-" : "") + group.getName();
        BannerSpec spec = generateSpec(seedInput, colorHint);
        group.setBannerSeed(spec.seed());
        group.setBannerColor1(spec.color1());
        group.setBannerColor2(spec.color2());
        group.setBannerPattern(spec.pattern());
    }

    private static Palette pickPalette(String colorHint, int hash) {
        if (colorHint != null && !colorHint.isBlank()) {
            String lower = colorHint.toLowerCase(Locale.ROOT);
            if (lower.contains("green")) return PALETTES.get(3);
            if (lower.contains("pink") || lower.contains("red")) return PALETTES.get(5);
            if (lower.contains("orange") || lower.contains("gold") || lower.contains("yellow")) return PALETTES.get(6);
            if (lower.contains("dark") || lower.contains("gray") || lower.contains("black")) return PALETTES.get(7);
            for (Palette p : PALETTES) {
                if (lower.contains(p.name())) {
                    return p;
                }
            }
        }
        return PALETTES.get(Math.floorMod(hash, PALETTES.size()));
    }

    private static int stableHash(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return ((digest[0] & 0xFF) << 24)
                    | ((digest[1] & 0xFF) << 16)
                    | ((digest[2] & 0xFF) << 8)
                    | (digest[3] & 0xFF);
        } catch (Exception e) {
            return input.hashCode();
        }
    }
}
