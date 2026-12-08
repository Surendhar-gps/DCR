package com.brainora.brainora.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.hslf.usermodel.HSLFSlideShow;
import org.apache.poi.hslf.usermodel.HSLFTextShape;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.StudyResource;

@Service
public class AiService {

    private static final int MAX_CONTEXT_CHARS = 12000;

    private final StudyResourceService resourceService;
    private final RestClient restClient;

    @Value("${ai.api-key:}")
    private String apiKey;

    @Value("${ai.model:gemini-2.5-flash}")
    private String model;

    public AiService(StudyResourceService resourceService) {
        this.resourceService = resourceService;
        this.restClient = RestClient.create();
    }

    public record AttachedResource(Long id, String title, String filename) {
    }

    public record AiResponse(
            String answer,
            boolean configured,
            List<AttachedResource> attachedResources
    ) {
    }

    public AiResponse ask(String prompt, List<Long> resourceIds) {
        String cleanPrompt = prompt == null ? "" : prompt.trim();
        if (cleanPrompt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Please enter a question.");
        }

        List<AttachedResource> attached = new ArrayList<>();
        StringBuilder context = new StringBuilder();

        if (resourceIds != null && !resourceIds.isEmpty()) {
            for (Long id : resourceIds.stream().distinct().limit(3).toList()) {
                StudyResource resource = resourceService.getResource(id);
                attached.add(new AttachedResource(
                        resource.getId(),
                        resource.getTitle(),
                        resource.getOriginalFilename()
                ));

                String extracted = extractResourceText(resource);
                context.append("\n--- Resource: ").append(resource.getTitle())
                        .append(" (").append(resource.getOriginalFilename()).append(") ---\n")
                        .append(extracted).append("\n");
            }
        }

        String contextText = context.length() > MAX_CONTEXT_CHARS
                ? context.substring(0, MAX_CONTEXT_CHARS) + "\n...[truncated]"
                : context.toString();

        if (apiKey == null || apiKey.isBlank()) {
            String fallback = buildUnconfiguredFallback(cleanPrompt, attached, contextText);
            return new AiResponse(fallback, false, attached);
        }

        String systemInstruction = contextText.isBlank()
                ? "You are Spark AI, a helpful study and office assistant for D- Office. Answer clearly and concisely."
                : "You are Spark AI, an intelligent assistant for D- Office. Use the attached resource content below to answer the user's question accurately. If the answer is not in the resource, state that clearly.\n"
                        + contextText;

        String fullPrompt = systemInstruction + "\n\nStudent Question: " + cleanPrompt;

        try {
            String answer = callGemini(fullPrompt);
            return new AiResponse(answer, true, attached);
        } catch (Exception ex) {
            String fallback = "Spark AI could not reach the Gemini API (" + ex.getMessage() + ")."
                    + (contextText.isBlank() ? "" : "\n\nExtracted excerpt from attached resource:\n" + previewExcerpt(contextText));
            return new AiResponse(fallback, false, attached);
        }
    }

    @SuppressWarnings("unchecked")
    private String callGemini(String prompt) {
        String url = "https://generativelanguage.googleapis.com/v1beta/models/"
                + model + ":generateContent?key=" + apiKey.trim();

        Map<String, Object> body = Map.of(
                "contents", List.of(
                        Map.of("parts", List.of(Map.of("text", prompt)))
                )
        );

        Map<String, Object> response = restClient.post()
                .uri(url)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(Map.class);

        if (response == null) {
            throw new IllegalStateException("Empty response from Gemini API");
        }

        List<Map<String, Object>> candidates = (List<Map<String, Object>>) response.get("candidates");
        if (candidates == null || candidates.isEmpty()) {
            throw new IllegalStateException("No answer candidates returned");
        }

        Map<String, Object> content = (Map<String, Object>) candidates.get(0).get("content");
        if (content == null) {
            throw new IllegalStateException("Missing candidate content");
        }

        List<Map<String, Object>> parts = (List<Map<String, Object>>) content.get("parts");
        if (parts == null || parts.isEmpty()) {
            throw new IllegalStateException("Missing candidate text parts");
        }

        Object text = parts.get(0).get("text");
        return text == null ? "" : text.toString();
    }

    private String buildUnconfiguredFallback(
            String prompt,
            List<AttachedResource> attached,
            String contextText
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("Spark AI is ready, but no `AI_API_KEY` (Gemini API key) is configured on the backend yet.");
        if (!attached.isEmpty()) {
            sb.append("\n\nAttached resource(s) read successfully: ");
            sb.append(String.join(", ", attached.stream().map(AttachedResource::title).toList()));
            sb.append("\n\nPreview of extracted content:\n").append(previewExcerpt(contextText));
        } else {
            sb.append("\n\nTip: Set `AI_API_KEY` in `dc-backend/.env` and restart the server to enable full AI answers for: \"")
                    .append(prompt).append("\".");
        }
        return sb.toString();
    }

    private static String previewExcerpt(String text) {
        String trimmed = text == null ? "" : text.trim();
        return trimmed.length() > 700 ? trimmed.substring(0, 700) + "..." : trimmed;
    }

    private String extractResourceText(StudyResource resource) {
        byte[] bytes = loadBytes(resource);
        if (bytes == null || bytes.length == 0) {
            return "[File bytes unavailable for " + resource.getOriginalFilename() + "]";
        }

        String name = resource.getOriginalFilename() == null
                ? ""
                : resource.getOriginalFilename().toLowerCase(Locale.ROOT);

        try {
            if (name.endsWith(".pdf")) {
                try (PDDocument doc = Loader.loadPDF(bytes)) {
                    PDFTextStripper stripper = new PDFTextStripper();
                    stripper.setEndPage(Math.min(doc.getNumberOfPages(), 20));
                    String text = stripper.getText(doc).trim();
                    return text.isEmpty() ? "[Scanned/image PDF — no selectable text found]" : text;
                }
            }
            if (name.endsWith(".docx")) {
                try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes));
                     XWPFWordExtractor ext = new XWPFWordExtractor(doc)) {
                    return ext.getText().trim();
                }
            }
            if (name.endsWith(".doc")) {
                try (HWPFDocument doc = new HWPFDocument(new ByteArrayInputStream(bytes));
                     WordExtractor ext = new WordExtractor(doc)) {
                    return ext.getText().trim();
                }
            }
            if (name.endsWith(".pptx")) {
                try (XMLSlideShow ppt = new XMLSlideShow(new ByteArrayInputStream(bytes))) {
                    StringBuilder sb = new StringBuilder();
                    ppt.getSlides().forEach(slide -> slide.getShapes().forEach(shape -> {
                        if (shape instanceof XSLFTextShape textShape) {
                            sb.append(textShape.getText()).append("\n");
                        }
                    }));
                    return sb.toString().trim();
                }
            }
            if (name.endsWith(".ppt")) {
                try (HSLFSlideShow ppt = new HSLFSlideShow(new ByteArrayInputStream(bytes))) {
                    StringBuilder sb = new StringBuilder();
                    ppt.getSlides().forEach(slide -> slide.getShapes().forEach(shape -> {
                        if (shape instanceof HSLFTextShape textShape) {
                            sb.append(textShape.getText()).append("\n");
                        }
                    }));
                    return sb.toString().trim();
                }
            }
            if (name.endsWith(".mp4")) {
                return "[Video resource: " + resource.getTitle() + " (" + resource.getOriginalFilename() + ")]";
            }
        } catch (Exception e) {
            return "[Could not parse text from " + resource.getOriginalFilename() + ": " + e.getMessage() + "]";
        }

        return "[Unsupported file format for text extraction]";
    }

    private byte[] loadBytes(StudyResource resource) {
        Optional<byte[]> dbBytes = resourceService.getDatabaseFile(resource.getId());
        if (dbBytes.isPresent()) {
            return dbBytes.get();
        }
        try {
            Path path = resourceService.resolveFilePath(resource);
            if (Files.isRegularFile(path)) {
                return Files.readAllBytes(path);
            }
        } catch (IOException ignored) {
        }
        return null;
    }
}
