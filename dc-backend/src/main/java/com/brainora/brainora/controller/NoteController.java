package com.brainora.brainora.controller;

import java.util.List;
import java.util.concurrent.TimeUnit;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.brainora.brainora.entity.NoteImageData;
import com.brainora.brainora.service.NoteService;

@RestController
@RequestMapping("/api/notes")
public class NoteController {

    public record NoteRequest(
            String title,
            String contentHtml,
            String colorLabel,
            Boolean pinned,
            List<Long> taggedResourceIds
    ) {
    }

    private final NoteService noteService;

    public NoteController(NoteService noteService) {
        this.noteService = noteService;
    }

    @GetMapping
    public List<NoteService.NoteView> list(
            @RequestParam(defaultValue = "false") boolean trashed,
            Authentication authentication
    ) {
        return noteService.list(authentication.getName(), trashed);
    }

    @GetMapping("/{id}")
    public NoteService.NoteView get(@PathVariable Long id, Authentication authentication) {
        return noteService.get(authentication.getName(), id);
    }

    @PostMapping
    public NoteService.NoteView create(@RequestBody NoteRequest request, Authentication authentication) {
        return noteService.create(
                authentication.getName(),
                request != null ? request.title() : null,
                request != null ? request.contentHtml() : "",
                request != null ? request.colorLabel() : "default",
                request != null ? request.pinned() : Boolean.FALSE,
                request != null ? request.taggedResourceIds() : null
        );
    }

    @PatchMapping("/{id}")
    public NoteService.NoteView update(
            @PathVariable Long id,
            @RequestBody NoteRequest request,
            Authentication authentication
    ) {
        return noteService.update(
                authentication.getName(),
                id,
                request != null ? request.title() : null,
                request != null ? request.contentHtml() : null,
                request != null ? request.colorLabel() : null,
                request != null ? request.pinned() : null,
                request != null ? request.taggedResourceIds() : null
        );
    }

    @PostMapping("/{id}/trash")
    public NoteService.NoteView moveToTrash(@PathVariable Long id, Authentication authentication) {
        return noteService.moveToTrash(authentication.getName(), id);
    }

    @PostMapping("/{id}/restore")
    public NoteService.NoteView restore(@PathVariable Long id, Authentication authentication) {
        return noteService.restore(authentication.getName(), id);
    }

    @DeleteMapping("/{id}")
    public void deletePermanently(@PathVariable Long id, Authentication authentication) {
        noteService.deletePermanently(authentication.getName(), id);
    }

    @PostMapping("/images")
    public NoteService.NoteImageUploadView uploadImage(
            @RequestParam("file") MultipartFile file,
            Authentication authentication
    ) {
        return noteService.uploadImage(authentication.getName(), file);
    }

    @GetMapping("/images/{imageId}")
    public ResponseEntity<byte[]> getImage(@PathVariable Long imageId, Authentication authentication) {
        NoteImageData img = noteService.getOwnedImage(authentication.getName(), imageId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(img.getContentType()))
                .cacheControl(CacheControl.maxAge(30, TimeUnit.DAYS).cachePrivate())
                .body(img.getData());
    }
}
