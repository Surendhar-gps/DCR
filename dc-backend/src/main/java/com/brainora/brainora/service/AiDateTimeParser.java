package com.brainora.brainora.service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AiDateTimeParser {

    public static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Kolkata");

    private static final Pattern RELATIVE_IN = Pattern.compile(
            "\\bin\\s+(\\d+)\\s+(minute|minutes|min|mins|hour|hours|hr|hrs|day|days)\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern TIME_12H = Pattern.compile(
            "\\b(1[0-2]|0?[1-9])(?::([0-5]\\d))?\\s*(am|pm)\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern TIME_24H = Pattern.compile(
            "\\b([01]?\\d|2[0-3]):([0-5]\\d)\\b"
    );

    private AiDateTimeParser() {
    }

    public static ZoneId resolveZone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return DEFAULT_ZONE;
        }
        try {
            return ZoneId.of(timezone.trim());
        } catch (Exception ignored) {
            return DEFAULT_ZONE;
        }
    }

    public static Optional<LocalDateTime> parseDateTime(String input, String timezone) {
        if (input == null || input.isBlank()) {
            return Optional.empty();
        }
        ZoneId zone = resolveZone(timezone);
        String trimmed = input.trim();

        // 1. Direct ISO LocalDateTime or Offset/Instant
        try {
            return Optional.of(LocalDateTime.parse(trimmed, DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        } catch (Exception ignored) {
        }
        try {
            OffsetDateTime odt = OffsetDateTime.parse(trimmed, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
            return Optional.of(odt.atZoneSameInstant(zone).toLocalDateTime());
        } catch (Exception ignored) {
        }
        try {
            Instant instant = Instant.parse(trimmed);
            return Optional.of(LocalDateTime.ofInstant(instant, zone));
        } catch (Exception ignored) {
        }

        ZonedDateTime now = ZonedDateTime.now(zone);
        String lower = trimmed.toLowerCase(Locale.ROOT);

        // 2. Relative offset ("in 2 hours", "in 30 minutes")
        Matcher inMatcher = RELATIVE_IN.matcher(lower);
        if (inMatcher.find()) {
            long amount = Long.parseLong(inMatcher.group(1));
            String unit = inMatcher.group(2);
            ZonedDateTime target = switch (unit.charAt(0)) {
                case 'm' -> now.plusMinutes(amount);
                case 'h' -> now.plusHours(amount);
                default -> now.plusDays(amount);
            };
            return Optional.of(target.toLocalDateTime().withSecond(0).withNano(0));
        }

        // 3. Date + Time extraction
        LocalDate date = extractDate(lower, now.toLocalDate());
        LocalTime time = extractTime(lower);

        if (date == null && time == null) {
            return Optional.empty();
        }
        if (date != null && time == null) {
            // Caller provided a date (e.g. "tomorrow", "Friday") with no time at all
            return Optional.empty();
        }
        if (date == null) {
            // Time only (e.g. "at 8 pm"): today if still ahead, otherwise tomorrow
            LocalDate candidate = now.toLocalDate();
            if (LocalDateTime.of(candidate, time).isBefore(now.toLocalDateTime().minusMinutes(1))) {
                candidate = candidate.plusDays(1);
            }
            date = candidate;
        }

        return Optional.of(LocalDateTime.of(date, time));
    }

    private static LocalDate extractDate(String lower, LocalDate today) {
        Matcher isoDate = Pattern.compile("\\b(\\d{4}-\\d{2}-\\d{2})\\b").matcher(lower);
        if (isoDate.find()) {
            try {
                return LocalDate.parse(isoDate.group(1));
            } catch (Exception ignored) {
            }
        }
        if (lower.contains("day after tomorrow")) {
            return today.plusDays(2);
        }
        if (lower.contains("tomorrow")) {
            return today.plusDays(1);
        }
        if (lower.contains("today") || lower.contains("tonight")) {
            return today;
        }

        DayOfWeek dow = matchDayOfWeek(lower);
        if (dow != null) {
            boolean forceNextWeek = lower.contains("next " + dow.name().toLowerCase(Locale.ROOT));
            if (forceNextWeek) {
                return today.with(TemporalAdjusters.next(dow));
            }
            return today.with(TemporalAdjusters.nextOrSame(dow));
        }
        return null;
    }

    private static DayOfWeek matchDayOfWeek(String lower) {
        if (lower.contains("monday") || lower.matches(".*\\bmon\\b.*")) return DayOfWeek.MONDAY;
        if (lower.contains("tuesday") || lower.matches(".*\\btue\\b.*")) return DayOfWeek.TUESDAY;
        if (lower.contains("wednesday") || lower.matches(".*\\bwed\\b.*")) return DayOfWeek.WEDNESDAY;
        if (lower.contains("thursday") || lower.matches(".*\\bthu\\b.*")) return DayOfWeek.THURSDAY;
        if (lower.contains("friday") || lower.matches(".*\\bfri\\b.*")) return DayOfWeek.FRIDAY;
        if (lower.contains("saturday") || lower.matches(".*\\bsat\\b.*")) return DayOfWeek.SATURDAY;
        if (lower.contains("sunday") || lower.matches(".*\\bsun\\b.*")) return DayOfWeek.SUNDAY;
        return null;
    }

    private static LocalTime extractTime(String lower) {
        if (lower.contains("noon")) return LocalTime.NOON;
        if (lower.contains("midnight")) return LocalTime.MIDNIGHT;

        Matcher m12 = TIME_12H.matcher(lower);
        if (m12.find()) {
            int hour = Integer.parseInt(m12.group(1));
            int minute = m12.group(2) == null ? 0 : Integer.parseInt(m12.group(2));
            String ampm = m12.group(3).toLowerCase(Locale.ROOT);
            if ("pm".equals(ampm) && hour != 12) hour += 12;
            if ("am".equals(ampm) && hour == 12) hour = 0;
            return LocalTime.of(hour, minute);
        }

        Matcher m24 = TIME_24H.matcher(lower);
        if (m24.find()) {
            int hour = Integer.parseInt(m24.group(1));
            int minute = Integer.parseInt(m24.group(2));
            return LocalTime.of(hour, minute);
        }

        return null;
    }

    public static Optional<LocalDateTime> parseDateTimeUtc(String input, String timezone) {
        if (input == null || input.isBlank()) {
            return Optional.empty();
        }
        String trimmed = input.trim();
        try {
            Instant instant = Instant.parse(trimmed);
            return Optional.of(LocalDateTime.ofInstant(instant, ZoneOffset.UTC));
        } catch (Exception ignored) {
        }
        try {
            OffsetDateTime odt = OffsetDateTime.parse(trimmed, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
            return Optional.of(odt.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime());
        } catch (Exception ignored) {
        }
        ZoneId zone = resolveZone(timezone);
        return parseDateTime(trimmed, zone.getId())
                .map(local -> local.atZone(zone).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime());
    }

    public static Instant toUtcInstant(LocalDateTime utcLocalDateTime) {
        return utcLocalDateTime == null ? null : utcLocalDateTime.toInstant(ZoneOffset.UTC);
    }

    public static String formatUtc(LocalDateTime utcLocalDateTime, String timezone, DateTimeFormatter formatter) {
        if (utcLocalDateTime == null) return "";
        ZoneId zone = resolveZone(timezone);
        return utcLocalDateTime.toInstant(ZoneOffset.UTC).atZone(zone).format(formatter);
    }

    public static String formatUtc(Instant instant, String timezone, DateTimeFormatter formatter) {
        if (instant == null) return "";
        ZoneId zone = resolveZone(timezone);
        return instant.atZone(zone).format(formatter);
    }
}
