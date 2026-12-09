package com.brainora.brainora.service;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.Note;
import com.brainora.brainora.entity.NoteImageData;
import com.brainora.brainora.entity.StudyResource;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.NoteImageRepository;
import com.brainora.brainora.repository.NoteRepository;
import com.brainora.brainora.repository.StudyResourceRepository;
import com.brainora.brainora.repository.UserRepository;

@Service
public class NoteService {

    private static final long MAX_NOTE_IMAGE_BYTES = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_LABELS = Set.of("default", "blue", "green", "amber", "rose", "purple");

    private static final Pattern SCRIPT_TAG = Pattern.compile("(?is)<(script|iframe|object|embed|style)[^>]*>.*?</\\1>");
    private static final Pattern VOID_DANGER_TAG = Pattern.compile("(?is)<(script|iframe|object|embed|meta|link|base)[^>]*/?>");
    private static final Pattern EVENT_ATTR = Pattern.compile("(?is)\\s+on[a-z]+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)");
    private static final Pattern JS_PROTO = Pattern.compile("(?is)(href|src)\\s*=\\s*([\"'])\\s*(javascript|vbscript):[^\"']*\\2");

    public record TaggedResourceView(Long id, String title, String originalFilename) {
    }

    public record NoteView(
            Long id,
            String title,
            String contentHtml,
            String colorLabel,
            boolean pinned,
            boolean trashed,
            Instant trashedAt,
            List<TaggedResourceView> taggedResources,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record NoteImageUploadView(Long id, String url, String contentType) {
    }

    private final NoteRepository noteRepository;
    private final NoteImageRepository noteImageRepository;
    private final UserRepository userRepository;
    private final StudyResourceRepository resourceRepository;

    public NoteService(
            NoteRepository noteRepository,
            NoteImageRepository noteImageRepository,
            UserRepository userRepository,
            StudyResourceRepository resourceRepository
    ) {
        this.noteRepository = noteRepository;
        this.noteImageRepository = noteImageRepository;
        this.userRepository = userRepository;
        this.resourceRepository = resourceRepository;
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private Note findOwnedNote(Long noteId, Long userId) {
        Note note = noteRepository.findById(noteId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Note not found"));
        if (!Objects.equals(note.getUserId(), userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not have access to this note");
        }
        return note;
    }

    @Transactional(readOnly = true)
    public List<NoteView> list(String email, boolean trashed) {
        User me = findUser(email);
        List<Note> notes = noteRepository.findByUserIdAndTrashedOrderByPinnedDescUpdatedAtDesc(me.getId(), trashed);
        Map<Long, TaggedResourceView> resourceMap = loadTaggedResources(notes);
        return notes.stream().map(n -> toView(n, resourceMap)).toList();
    }

    @Transactional(readOnly = true)
    public NoteView get(String email, Long id) {
        User me = findUser(email);
        Note note = findOwnedNote(id, me.getId());
        return toView(note, loadTaggedResources(List.of(note)));
    }

    @Transactional
    public NoteView create(
            String email,
            String title,
            String contentHtml,
            String colorLabel,
            Boolean pinned,
            List<Long> taggedResourceIds
    ) {
        User me = findUser(email);
        Note note = new Note();
        note.setUserId(me.getId());
        note.setTitle(normalizeTitle(title));
        note.setContentHtml(sanitizeHtml(contentHtml));
        note.setColorLabel(normalizeColorLabel(colorLabel));
        note.setPinned(Boolean.TRUE.equals(pinned));
        note.setTrashed(false);
        note.setTrashedAt(null);
        note.setTaggedResourceIds(encodeTagIds(taggedResourceIds));
        note.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));

        Note saved = noteRepository.save(note);
        return toView(saved, loadTaggedResources(List.of(saved)));
    }

    @Transactional
    public NoteView update(
            String email,
            Long id,
            String title,
            String contentHtml,
            String colorLabel,
            Boolean pinned,
            List<Long> taggedResourceIds
    ) {
        User me = findUser(email);
        Note note = findOwnedNote(id, me.getId());

        if (title != null) {
            note.setTitle(normalizeTitle(title));
        }
        if (contentHtml != null) {
            note.setContentHtml(sanitizeHtml(contentHtml));
        }
        if (colorLabel != null) {
            note.setColorLabel(normalizeColorLabel(colorLabel));
        }
        if (pinned != null) {
            note.setPinned(pinned);
        }
        if (taggedResourceIds != null) {
            note.setTaggedResourceIds(encodeTagIds(taggedResourceIds));
        }
        note.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));

        Note saved = noteRepository.save(note);
        return toView(saved, loadTaggedResources(List.of(saved)));
    }

    @Transactional
    public NoteView moveToTrash(String email, Long id) {
        User me = findUser(email);
        Note note = findOwnedNote(id, me.getId());
        note.setTrashed(true);
        note.setPinned(false);
        note.setTrashedAt(LocalDateTime.now(ZoneOffset.UTC));
        note.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
        Note saved = noteRepository.save(note);
        return toView(saved, loadTaggedResources(List.of(saved)));
    }

    @Transactional
    public NoteView restore(String email, Long id) {
        User me = findUser(email);
        Note note = findOwnedNote(id, me.getId());
        note.setTrashed(false);
        note.setTrashedAt(null);
        note.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
        Note saved = noteRepository.save(note);
        return toView(saved, loadTaggedResources(List.of(saved)));
    }

    @Transactional
    public void deletePermanently(String email, Long id) {
        User me = findUser(email);
        Note note = findOwnedNote(id, me.getId());
        noteRepository.delete(note);
    }

    @Transactional
    public NoteImageUploadView uploadImage(String email, MultipartFile file) {
        User me = findUser(email);
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image file is required");
        }
        if (file.getSize() > MAX_NOTE_IMAGE_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image exceeds 5 MB limit");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not read image upload");
        }
        String mime = detectSafeImageMimeType(bytes);
        if (mime == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only PNG, JPG, and WebP images are allowed");
        }

        NoteImageData img = new NoteImageData();
        img.setUserId(me.getId());
        String orig = file.getOriginalFilename() == null ? "image" : file.getOriginalFilename().trim();
        img.setFilename(orig.length() > 190 ? orig.substring(0, 190) : orig);
        img.setContentType(mime);
        img.setData(bytes);

        NoteImageData saved = noteImageRepository.save(img);
        return new NoteImageUploadView(saved.getId(), "/api/notes/images/" + saved.getId(), mime);
    }

    @Transactional(readOnly = true)
    public NoteImageData getOwnedImage(String email, Long imageId) {
        User me = findUser(email);
        NoteImageData img = noteImageRepository.findById(imageId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Image not found"));
        if (!Objects.equals(img.getUserId(), me.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not have access to this image");
        }
        return img;
    }

    public static String sanitizeHtml(String html) {
        if (html == null || html.isBlank()) return "";
        String cleaned = SCRIPT_TAG.matcher(html).replaceAll("");
        cleaned = VOID_DANGER_TAG.matcher(cleaned).replaceAll("");
        cleaned = EVENT_ATTR.matcher(cleaned).replaceAll("");
        cleaned = JS_PROTO.matcher(cleaned).replaceAll("$1=$2#$2");
        return cleaned;
    }

    private static String normalizeTitle(String title) {
        if (title == null) return "Untitled note";
        String trimmed = title.trim();
        if (trimmed.isEmpty()) return "Untitled note";
        return trimmed.length() > 240 ? trimmed.substring(0, 240) : trimmed;
    }

    private static String normalizeColorLabel(String colorLabel) {
        if (colorLabel == null) return "default";
        String clean = colorLabel.trim().toLowerCase();
        return ALLOWED_LABELS.contains(clean) ? clean : "default";
    }

    private static String encodeTagIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return null;
        String joined = ids.stream().filter(Objects::nonNull).distinct()
                .map(String::valueOf).collect(Collectors.joining(","));
        return joined.isBlank() ? null : joined;
    }

    private static String detectSafeImageMimeType(byte[] b) {
        if (b == null || b.length < 12) return null;
        if (b[0] == (byte) 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47) {
            return "image/png";
        }
        if (b[0] == (byte) 0xFF && b[1] == (byte) 0xD8 && b[2] == (byte) 0xFF) {
            return "image/jpeg";
        }
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    private Map<Long, TaggedResourceView> loadTaggedResources(List<Note> notes) {
        Set<Long> ids = notes.stream()
                .map(Note::getTaggedResourceIds)
                .filter(s -> s != null && !s.isBlank())
                .flatMap(s -> Arrays.stream(s.split(",")))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> {
                    try {
                        return Long.parseLong(s);
                    } catch (NumberFormatException e) {
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        if (ids.isEmpty()) return Map.of();

        Map<Long, TaggedResourceView> map = new HashMap<>();
        for (StudyResource res : resourceRepository.findAllById(ids)) {
            map.put(res.getId(), new TaggedResourceView(res.getId(), res.getTitle(), res.getOriginalFilename()));
        }
        return map;
    }

    private NoteView toView(Note note, Map<Long, TaggedResourceView> resourceMap) {
        List<TaggedResourceView> tags = new ArrayList<>();
        if (note.getTaggedResourceIds() != null && !note.getTaggedResourceIds().isBlank()) {
            for (String part : note.getTaggedResourceIds().split(",")) {
                try {
                    Long id = Long.parseLong(part.trim());
                    TaggedResourceView v = resourceMap.get(id);
                    if (v != null) tags.add(v);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return new NoteView(
                note.getId(),
                note.getTitle(),
                note.getContentHtml(),
                note.getColorLabel(),
                note.isPinned(),
                note.isTrashed(),
                AiDateTimeParser.toUtcInstant(note.getTrashedAt()),
                tags,
                AiDateTimeParser.toUtcInstant(note.getCreatedAt()),
                AiDateTimeParser.toUtcInstant(note.getUpdatedAt())
        );
    }
}
