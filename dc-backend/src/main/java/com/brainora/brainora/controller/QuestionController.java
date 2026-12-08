package com.brainora.brainora.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.service.QuestionService;

@RestController
@RequestMapping("/api")
public class QuestionController {

    public record AskRequest(String title, String body, Boolean anonymous) {
    }

    public record AnswerRequest(String body, Boolean anonymous) {
    }

    private final QuestionService questionService;

    public QuestionController(QuestionService questionService) {
        this.questionService = questionService;
    }

    @GetMapping("/questions")
    public List<QuestionService.QuestionView> list(Authentication authentication) {
        return questionService.list(authentication.getName());
    }

    // Plain question (JSON), no file
    @PostMapping(value = "/questions", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<QuestionService.QuestionView> ask(
            @RequestBody AskRequest request,
            Authentication authentication
    ) {
        QuestionService.QuestionView created = questionService.ask(
                authentication.getName(),
                request.title(),
                request.body(),
                Boolean.TRUE.equals(request.anonymous()),
                null
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    // Question with an optional PDF (multipart form)
    @PostMapping(value = "/questions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<QuestionService.QuestionView> askWithFile(
            @RequestParam("title") String title,
            @RequestParam("body") String body,
            @RequestParam(value = "anonymous", defaultValue = "false") boolean anonymous,
            @RequestParam(value = "file", required = false) MultipartFile file,
            Authentication authentication
    ) {
        QuestionService.QuestionView created = questionService.ask(
                authentication.getName(), title, body, anonymous, file
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    // Plain answer (JSON), no file
    @PostMapping(value = "/questions/{id}/answers", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<QuestionService.QuestionView> answer(
            @PathVariable Long id,
            @RequestBody AnswerRequest request,
            Authentication authentication
    ) {
        QuestionService.QuestionView updated = questionService.answer(
                authentication.getName(),
                id,
                request.body(),
                Boolean.TRUE.equals(request.anonymous()),
                null
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(updated);
    }

    // Answer with an optional PDF (multipart form)
    @PostMapping(value = "/questions/{id}/answers", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<QuestionService.QuestionView> answerWithFile(
            @PathVariable Long id,
            @RequestParam("body") String body,
            @RequestParam(value = "anonymous", defaultValue = "false") boolean anonymous,
            @RequestParam(value = "file", required = false) MultipartFile file,
            Authentication authentication
    ) {
        QuestionService.QuestionView updated = questionService.answer(
                authentication.getName(), id, body, anonymous, file
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(updated);
    }

    // Opens / downloads an attached PDF (any signed-in student can read it)
    @GetMapping("/questions/attachments/{id}")
    public ResponseEntity<byte[]> attachment(
            @PathVariable Long id,
            Authentication authentication
    ) {
        var file = questionService.attachment(id);

        String safeName = file.getFilename().replaceAll("[\\r\\n\"]", "_");

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header("Content-Disposition", "inline; filename=\"" + safeName + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .body(file.getData());
    }

    @DeleteMapping("/questions/{id}")
    public ResponseEntity<Void> deleteQuestion(
            @PathVariable Long id,
            Authentication authentication
    ) {
        questionService.deleteQuestion(authentication.getName(), id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/answers/{id}")
    public ResponseEntity<Void> deleteAnswer(
            @PathVariable Long id,
            Authentication authentication
    ) {
        questionService.deleteAnswer(authentication.getName(), id);
        return ResponseEntity.noContent().build();
    }

    // Spring leaves the "message" of an error reply empty by default, so the
    // page only saw "Conflict" / "Bad Request". Send the real text instead.
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleStatus(ResponseStatusException ex) {

        String message = ex.getReason() != null && !ex.getReason().isBlank()
                ? ex.getReason()
                : "Request failed";

        return ResponseEntity
                .status(ex.getStatusCode())
                .body(Map.of(
                        "status", ex.getStatusCode().value(),
                        "message", message
                ));
    }
}