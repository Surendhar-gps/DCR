package com.brainora.brainora.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.dto.ResourceResponse;

import com.brainora.brainora.entity.ResourceFileData;
import com.brainora.brainora.entity.StudyResource;
import com.brainora.brainora.entity.User;

import com.brainora.brainora.repository.ResourceFileRepository;
import com.brainora.brainora.repository.StudyResourceRepository;
import com.brainora.brainora.repository.UserRepository;

@Service
public class StudyResourceService {

    private static final long MAX_DOCUMENT_SIZE =
            20L * 1024 * 1024;

    private static final long MAX_VIDEO_SIZE =
            25L * 1024 * 1024;

    private static final Set<String> DOCUMENT_EXTENSIONS =
            Set.of("pdf", "ppt", "pptx", "doc", "docx", "png", "jpg", "jpeg", "webp", "zip");

    private static final Set<String> BLOCKED_EXECUTABLES =
            Set.of("exe", "bat", "cmd", "msi", "sh", "ps1", "vbs", "js", "mjs", "jar", "com", "scr", "pif", "dll", "hta", "cpl");

    private static final Set<String> VIDEO_EXTENSIONS =
            Set.of("mp4");

    private static final String VIDEO_CONTENT_TYPE = "video/mp4";

    private final StudyResourceRepository resourceRepository;

    private final ResourceFileRepository resourceFileRepository;

    private final UserRepository userRepository;

    private final DocumentQualityService documentQualityService;

    @Value("${app.upload.dir:uploads/resources}")
    private String uploadDirectory;

    public StudyResourceService(
            StudyResourceRepository resourceRepository,
            ResourceFileRepository resourceFileRepository,
            UserRepository userRepository,
            DocumentQualityService documentQualityService
    ) {
        this.resourceRepository = resourceRepository;
        this.resourceFileRepository = resourceFileRepository;
        this.userRepository = userRepository;
        this.documentQualityService = documentQualityService;
    }

    // Result of uploading a resource
    public record UploadResult(
            ResourceResponse resource,
            String message
    ) {
    }

    // Upload a new study resource (no duplicate detection or credit system)
    @Transactional
    public UploadResult uploadResource(
            String email,
            String title,
            String department,
            String type,
            String semester,
            String subject,
            String description,
            MultipartFile file
    ) {

        validateFile(file);

        boolean video = isVideo(file.getOriginalFilename());

        if (video) {
            validateMp4Signature(file);
        } else {
            documentQualityService.validateDocument(file);
        }

        if (title == null || title.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Resource name is required"
            );
        }

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found"
                ));

        try {
            String originalFilename = Paths.get(
                    file.getOriginalFilename() == null
                            ? "uploaded-file"
                            : file.getOriginalFilename()
            ).getFileName().toString();

            String extension = getExtension(originalFilename);
            String storedFilename = UUID.randomUUID() + "." + extension;

            String resolvedDept = (department == null || department.isBlank())
                    ? "GENERAL" : department.trim();
            String resolvedType = (type == null || type.isBlank())
                    ? (video ? "Video" : "Resource") : type.trim();

            StudyResource resource = new StudyResource();
            resource.setTitle(title.trim());
            resource.setOriginalFilename(originalFilename);
            resource.setStoredFilename(storedFilename);
            resource.setStoragePath("database");

            if (video) {
                resource.setContentType(VIDEO_CONTENT_TYPE);
            } else {
                resource.setContentType(
                        file.getContentType() == null
                                ? "application/octet-stream"
                                : file.getContentType()
                );
            }

            resource.setFileSize(file.getSize());
            resource.setDepartment(resolvedDept);
            resource.setResourceType(resolvedType);
            resource.setSemester(semester == null || semester.isBlank() ? null : semester.trim());
            resource.setSubject(subject == null || subject.isBlank() ? null : subject.trim());
            resource.setDescription(description == null || description.isBlank() ? null : description.trim());
            resource.setUploader(user);

            StudyResource saved = resourceRepository.save(resource);

            resourceFileRepository.save(
                    new ResourceFileData(saved.getId(), file.getBytes())
            );

            return new UploadResult(
                    toResponse(saved),
                    "Resource uploaded successfully."
            );

        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to store or process uploaded file",
                    exception
            );
        }
    }


    // Get all uploaded resources

    @Transactional(readOnly = true)
    public List<ResourceResponse> getAllResources() {

        List<ResourceResponse> responses = resourceRepository
                .findAllByOrderByUploadedAtDesc()

                .stream()

                .map(this::toResponse)

                .toList();

        applyAvailability(responses);

        return responses;
    }


    // Resources uploaded by the logged-in user
    @Transactional(readOnly = true)
    public List<ResourceResponse> getMyUploads(String email) {
        List<ResourceResponse> result = resourceRepository
                .findByUploader_EmailOrderByUploadedAtDesc(email)
                .stream()
                .map(this::toResponse)
                .toList();

        applyAvailability(result);
        return result;
    }


    // Get a resource by ID

    @Transactional(readOnly = true)
    public StudyResource getResource(Long id) {

        return resourceRepository.findById(id)

                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Resource not found"
                ));
    }


    // Bytes of a file stored in the database.
    // Empty only for old resources saved on disk before this change.

    @Transactional(readOnly = true)
    public Optional<byte[]> getDatabaseFile(Long resourceId) {

        return resourceFileRepository.findById(resourceId)
                .map(ResourceFileData::getData);
    }


    // True when the file can still be opened: stored in the database, or
    // (old resources) present in the uploads folder.
    @Transactional(readOnly = true)
    public boolean isFileAvailable(StudyResource resource) {

        if (resourceFileRepository.existsById(resource.getId())) {
            return true;
        }

        return diskFileExists(resource);
    }

    // Throws 410 "Resource unavailable" when the file is missing
    @Transactional(readOnly = true)
    public void requireAvailable(StudyResource resource) {

        if (!isFileAvailable(resource)) {
            throw new ResponseStatusException(
                    HttpStatus.GONE,
                    "Resource unavailable"
            );
        }
    }

    private boolean diskFileExists(StudyResource resource) {

        try {
            return Files.isRegularFile(resolveFilePath(resource));
        } catch (ResponseStatusException exception) {
            return false;
        }
    }

    // Marks each response as available or not, using ONE query for the
    // database files (the lists can be long).
    private void applyAvailability(List<ResourceResponse> responses) {

        if (responses.isEmpty()) {
            return;
        }

        Set<Long> databaseIds = new HashSet<>(
                resourceFileRepository.findAllResourceIds()
        );

        List<Long> notInDatabase = responses.stream()
                .map(ResourceResponse::getId)
                .filter(id -> !databaseIds.contains(id))
                .toList();

        Map<Long, StudyResource> old = notInDatabase.isEmpty()
                ? Map.of()
                : resourceRepository.findAllById(notInDatabase)
                        .stream()
                        .collect(Collectors.toMap(
                                StudyResource::getId,
                                Function.identity()
                        ));

        for (ResourceResponse response : responses) {

            boolean available = databaseIds.contains(response.getId());

            if (!available) {
                StudyResource entity = old.get(response.getId());
                available = entity != null && diskFileExists(entity);
            }

            response.setAvailable(available);
        }
    }

    // Reads one slice of a stored file (used for fast preview and streaming).
    // New files come from the database; old files come from the disk folder.

    @Transactional(readOnly = true)
    public byte[] readStoredChunk(
            StudyResource resource,
            long start,
            int length
    ) throws IOException {

        if (resourceFileRepository.existsById(resource.getId())) {

            byte[] chunk = resourceFileRepository.readChunk(
                    resource.getId(),
                    (int) start + 1,
                    length
            );

            return chunk == null ? new byte[0] : chunk;
        }

        Path path = resolveFilePath(resource);

        if (!Files.isRegularFile(path)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Stored file not found"
            );
        }

        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {

            byte[] buffer = new byte[length];

            file.seek(start);
            file.readFully(buffer);

            return buffer;
        }
    }


    // Delete a resource uploaded by the logged-in user (403 if not the uploader).
    @Transactional
    public void deleteResource(Long id, String email) {

        StudyResource resource = resourceRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Resource not found"
                ));

        if (resource.getUploader() == null
                || resource.getUploader().getEmail() == null
                || !resource.getUploader().getEmail().equalsIgnoreCase(email)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You can only delete resources you uploaded."
            );
        }

        try {
            Files.deleteIfExists(resolveFilePath(resource));
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to delete stored file",
                    exception
            );
        }

        resourceFileRepository.deleteById(id);
        resourceRepository.delete(resource);
    }

    private ResourceResponse toResponse(StudyResource resource) {

        String email = resource.getUploader().getEmail();
        String uploaderName = resource.getUploader().getName();

        ResourceResponse dto = new ResourceResponse(
                resource.getId(),
                resource.getTitle(),
                resource.getOriginalFilename(),
                resource.getContentType(),
                resource.getFileSize(),
                resource.getDepartment(),
                resource.getResourceType(),
                resource.getSemester(),
                resource.getSubject(),
                resource.getDescription(),
                uploaderName,
                email,
                resource.getUploadedAt()
        );
        dto.setUploaderAvatarUrl(UserProfileService.buildAvatarUrl(resource.getUploader()));
        return dto;
    }


    // Validate uploaded file (type and size)

    private void validateFile(MultipartFile file) {

        if (file == null || file.isEmpty()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Please select a file"
            );
        }

        String filename = file.getOriginalFilename();
        if (filename != null) {
            String lowerName = filename.toLowerCase();
            if (lowerName.contains("..") || lowerName.contains("\0")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid filename");
            }
            for (String blocked : BLOCKED_EXECUTABLES) {
                if (lowerName.endsWith("." + blocked) || lowerName.contains("." + blocked + ".")) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Executable and script files (." + blocked + ") are blocked for security."
                    );
                }
            }
        }

        String extension = filename == null ? "" : getExtension(filename);

        boolean isDocument = DOCUMENT_EXTENSIONS.contains(extension);
        boolean isVideo = VIDEO_EXTENSIONS.contains(extension);

        if (!isDocument && !isVideo) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Allowed file types: PDF, DOC, DOCX, PPT, PPTX, PNG, JPG, WEBP, ZIP, and MP4"
            );
        }

        long maxSize = isVideo ? MAX_VIDEO_SIZE : MAX_DOCUMENT_SIZE;

        if (file.getSize() > maxSize) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    isVideo
                            ? "Video size must not exceed 25 MB"
                            : "File size must not exceed 20 MB"
            );
        }
    }


    // An MP4 file has the letters "ftyp" at byte positions 4 to 7.

    private void validateMp4Signature(MultipartFile file) {

        try (InputStream inputStream = file.getInputStream()) {

            byte[] header = inputStream.readNBytes(12);

            boolean valid = header.length >= 8
                    && header[4] == 'f'
                    && header[5] == 't'
                    && header[6] == 'y'
                    && header[7] == 'p';

            if (!valid) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "This file is not a valid MP4 video"
                );
            }

        } catch (IOException exception) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to read uploaded file",
                    exception
            );
        }
    }


    private boolean isVideo(String filename) {

        return filename != null
                && VIDEO_EXTENSIONS.contains(getExtension(filename));
    }


    // Works for new rows (file name only) and old rows (absolute path):
    // only the file name part is used, inside the configured upload folder.
    public Path resolveFilePath(StudyResource resource) {

        Path uploadPath = Paths.get(uploadDirectory)
                .toAbsolutePath()
                .normalize();

        Path resolved = uploadPath
                .resolve(resource.getStoredFilename())
                .normalize();

        if (!resolved.startsWith(uploadPath)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid file path"
            );
        }

        return resolved;
    }

    private String getExtension(String filename) {

        int dotIndex = filename.lastIndexOf('.');

        if (dotIndex < 0 || dotIndex == filename.length() - 1) {

            return "";
        }

        return filename.substring(dotIndex + 1).toLowerCase();
    }

    private void deleteStoredFile(Path destination) {

        if (destination == null) {
            return;
        }

        try {
            Files.deleteIfExists(destination);
        } catch (IOException ignored) {
            // Preserve the original exception.
        }
    }
}