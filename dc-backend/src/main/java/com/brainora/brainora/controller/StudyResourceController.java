package com.brainora.brainora.controller;
import com.brainora.brainora.dto.ResourceResponse;
import com.brainora.brainora.entity.StudyResource;
import com.brainora.brainora.service.PdfCompressionService;
import com.brainora.brainora.service.PreviewTokenService;
import com.brainora.brainora.service.StudyResourceService;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;


@RestController
@RequestMapping("/api/resources")
public class StudyResourceController {

    // A video player asks for pieces of this size, one after another.
    private static final int STREAM_CHUNK_BYTES = 2 * 1024 * 1024;

    private final StudyResourceService resourceService;

    private final PreviewTokenService previewTokenService;

    private final PdfCompressionService pdfCompressionService;

    public StudyResourceController(
            StudyResourceService resourceService,
            PreviewTokenService previewTokenService,
            PdfCompressionService pdfCompressionService
    ) {
        this.resourceService = resourceService;
        this.previewTokenService = previewTokenService;
        this.pdfCompressionService = pdfCompressionService;
    }

    @PostMapping(
            value = "/compress-pdf",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<Resource> compressPdf(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "preset", defaultValue = "balanced") String preset
    ) {
        PdfCompressionService.CompressedPdfResult res = pdfCompressionService.compress(file, preset);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(res.suggestedFilename())
                .build();
        InputStream bodyStream;
        try {
            InputStream raw = Files.newInputStream(res.resultPath());
            bodyStream = new FilterInputStream(raw) {
                @Override
                public void close() throws IOException {
                    try {
                        super.close();
                    } finally {
                        PdfCompressionService.deleteQuietly(res.resultPath());
                    }
                }
            };
        } catch (IOException ex) {
            PdfCompressionService.deleteQuietly(res.resultPath());
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Unable to stream compressed PDF.");
        }

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(res.compressedSize())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Original-Size", String.valueOf(res.originalSize()))
                .header("X-Compressed-Size", String.valueOf(res.compressedSize()))
                .header("X-Saved-Percent", String.valueOf(res.savedPercent()))
                .header("X-Images-Optimized", String.valueOf(res.imagesOptimized()))
                .header("X-Already-Optimized", String.valueOf(res.alreadyOptimized()))
                .body(new InputStreamResource(bodyStream));
    }

    // Verify resource exists and file is available before opening.
    private void authorizeAccess(Long id, Authentication authentication) {
        StudyResource resource = resourceService.getResource(id);
        resourceService.requireAvailable(resource);
    }

    // Upload resource (Name + File required; metadata optional)
    @PostMapping(
            value = "/upload",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<?> uploadResource(
            @RequestParam("title") String title,
            @RequestParam(value = "department", required = false) String department,
            @RequestParam(value = "type", required = false) String type,
            @RequestParam(value = "semester", required = false) String semester,
            @RequestParam(value = "subject", required = false) String subject,
            @RequestParam(value = "description", required = false) String description,
            @RequestParam("file") MultipartFile file,
            Authentication authentication
    ) {
        StudyResourceService.UploadResult result =
                resourceService.uploadResource(
                        authentication.getName(),
                        title,
                        department,
                        type,
                        semester,
                        subject,
                        description,
                        file
                );

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", result.message());
        body.put("resource", result.resource());

        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    // Get all resources
    @GetMapping
    public ResponseEntity<List<ResourceResponse>> getAllResources() {
        return ResponseEntity.ok(resourceService.getAllResources());
    }

    // Get current user's uploads
    @GetMapping("/my-uploads")
    public ResponseEntity<List<ResourceResponse>> getMyUploads(
            Authentication authentication
    ) {
        return ResponseEntity.ok(
                resourceService.getMyUploads(authentication.getName())
        );
    }

    // Preview resource
    @GetMapping("/{id}/preview")
    public ResponseEntity<Resource> previewResource(
            @PathVariable Long id,
            Authentication authentication
    ) {
        authorizeAccess(id, authentication);
        return serveFile(id, true);
    }

    // Download resource
    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> downloadResource(
            @PathVariable Long id,
            Authentication authentication
    ) {
        authorizeAccess(id, authentication);
        return serveFile(id, false);
    }

    // Step 1 (needs login): get a short-lived link for preview or download.
    @GetMapping("/{id}/preview-link")
    public ResponseEntity<Map<String, String>> previewLink(
            @PathVariable Long id,
            Authentication authentication
    ) {
        authorizeAccess(id, authentication);

        String token = previewTokenService.create(id);

        return ResponseEntity.ok(Map.of(
                "url",
                "/api/resources/" + id + "/stream?token=" + token
        ));
    }

    // Step 2 (checked by the signed token): the browser opens this link
    // itself. It answers Range requests with small pieces, so videos start
    // playing and PDFs start showing before the whole file has arrived.
    @GetMapping("/{id}/stream")
    public ResponseEntity<byte[]> stream(
            @PathVariable Long id,
            @RequestParam("token") String token,
            @RequestParam(value = "download", defaultValue = "false") boolean download,
            @RequestHeader(value = HttpHeaders.RANGE, required = false) String rangeHeader
    ) {

        if (!previewTokenService.isValid(id, token)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "This link has expired. Please open it again."
            );
        }

        StudyResource resource = resourceService.getResource(id);

        long size = resource.getFileSize();

        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(resource.getContentType());
        } catch (Exception exception) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }

        ContentDisposition disposition = download
                ? ContentDisposition.attachment()
                        .filename(resource.getOriginalFilename())
                        .build()
                : ContentDisposition.inline()
                        .filename(resource.getOriginalFilename())
                        .build();

        try {

            // No Range header: send the whole file (downloads, small PDFs).
            if (rangeHeader == null || size == 0) {

                byte[] all = resourceService.readStoredChunk(
                        resource, 0, (int) size
                );

                return ResponseEntity.ok()
                        .contentType(mediaType)
                        .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                        .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                        .body(all);
            }

            long[] range = parseRange(rangeHeader, size);

            if (range == null) {
                return ResponseEntity
                        .status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                        .header(HttpHeaders.CONTENT_RANGE, "bytes */" + size)
                        .build();
            }

            long start = range[0];
            long end = range[1];

            byte[] chunk = resourceService.readStoredChunk(
                    resource, start, (int) (end - start + 1)
            );

            return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                    .contentType(mediaType)
                    .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                    .header(
                            HttpHeaders.CONTENT_RANGE,
                            "bytes " + start + "-" + end + "/" + size
                    )
                    .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                    .body(chunk);

        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to read stored file",
                    exception
            );
        }
    }

    // Understands "bytes=0-", "bytes=100-200" and "bytes=-500".
    // The piece is capped, so one request never reads a huge slice.
    private long[] parseRange(String header, long size) {

        if (!header.startsWith("bytes=") || header.contains(",")) {
            return null;
        }

        String[] parts = header.substring(6).trim().split("-", -1);

        if (parts.length != 2) {
            return null;
        }

        try {

            long start;
            long end;

            if (parts[0].isEmpty()) {

                long suffix = Long.parseLong(parts[1]);

                if (suffix <= 0) {
                    return null;
                }

                start = Math.max(size - suffix, 0);
                end = size - 1;

            } else {

                start = Long.parseLong(parts[0]);

                end = parts[1].isEmpty()
                        ? size - 1
                        : Long.parseLong(parts[1]);
            }

            if (start < 0 || start >= size || start > end) {
                return null;
            }

            end = Math.min(end, size - 1);
            end = Math.min(end, start + STREAM_CHUNK_BYTES - 1);

            return new long[] { start, end };

        } catch (NumberFormatException exception) {
            return null;
        }
    }

    // Delete resource
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteResource(
            @PathVariable Long id,
            Authentication authentication
    ) {
        resourceService.deleteResource(id, authentication.getName());
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<Resource> serveFile(Long id, boolean inline) {
        StudyResource resource = resourceService.getResource(id);

        try {
            Resource file;

            // Videos are stored in the database; documents are on disk.
            Optional<byte[]> databaseFile = resourceService.getDatabaseFile(id);

            if (databaseFile.isPresent()) {

                file = new ByteArrayResource(databaseFile.get());

            } else {

                Path filePath = resourceService.resolveFilePath(resource);

                if (!Files.exists(filePath) || !Files.isRegularFile(filePath)) {
                    throw new ResponseStatusException(
                            HttpStatus.NOT_FOUND, "Stored file not found"
                    );
                }

                file = new UrlResource(filePath.toUri());
            }

            String contentType = resource.getContentType();

            MediaType mediaType;
            try {
                mediaType = MediaType.parseMediaType(contentType);
            } catch (Exception exception) {
                mediaType = MediaType.APPLICATION_OCTET_STREAM;
            }

            ContentDisposition disposition = inline
                    ? ContentDisposition.inline()
                            .filename(resource.getOriginalFilename())
                            .build()
                    : ContentDisposition.attachment()
                            .filename(resource.getOriginalFilename())
                            .build();

            // Spring adds Accept-Ranges and handles Range requests for
            // Resource bodies, so video seeking works.
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .contentLength(resource.getFileSize())
                    .header(
                            HttpHeaders.CONTENT_DISPOSITION,
                            disposition.toString()
                    )
                    .body(file);

        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to read stored file",
                    exception
            );
        }
    }
}