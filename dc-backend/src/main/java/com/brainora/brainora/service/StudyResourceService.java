package com.brainora.brainora.service;

import java.io.IOException;
import java.math.BigDecimal;
import java.io.InputStream;
import java.io.RandomAccessFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

import java.util.ArrayList;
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

import com.brainora.brainora.entity.Contribution;
import com.brainora.brainora.entity.ResourceFileData;
import com.brainora.brainora.entity.StudyResource;
import com.brainora.brainora.entity.User;

import com.brainora.brainora.enums.ContributionType;

import com.brainora.brainora.repository.ResourceFileRepository;
import com.brainora.brainora.repository.StudyResourceRepository;
import com.brainora.brainora.repository.UserRepository;

@Service
public class StudyResourceService {

    // Every file (documents and videos) is stored in the database.
    // Keep these small on a free database (Neon free = limited storage).
    private static final long MAX_DOCUMENT_SIZE =
            25L * 1024 * 1024;

    private static final long MAX_VIDEO_SIZE =
            25L * 1024 * 1024;

    private static final Set<String> DOCUMENT_EXTENSIONS =
            Set.of("pdf", "ppt", "pptx", "doc", "docx");

    private static final Set<String> VIDEO_EXTENSIONS =
            Set.of("mp4");

    private static final String VIDEO_CONTENT_TYPE = "video/mp4";

    private final StudyResourceRepository resourceRepository;

    private final ResourceFileRepository resourceFileRepository;

    private final UserRepository userRepository;

    private final DuplicateDetectionService duplicateDetectionService;

    private final ContributionService contributionService;
    private final DocumentQualityService documentQualityService;
    private final CreditService creditService;

    @Value("${app.upload.dir:uploads/resources}")
    private String uploadDirectory;

    public StudyResourceService(
            StudyResourceRepository resourceRepository,
            ResourceFileRepository resourceFileRepository,
            UserRepository userRepository,
            DuplicateDetectionService duplicateDetectionService,
            ContributionService contributionService,
            DocumentQualityService documentQualityService,
            CreditService creditService
    ) {

        this.resourceRepository = resourceRepository;

        this.resourceFileRepository = resourceFileRepository;

        this.userRepository = userRepository;

        this.duplicateDetectionService = duplicateDetectionService;

        this.contributionService = contributionService;
        this.documentQualityService = documentQualityService;
        this.creditService = creditService;
    }

    // Result of uploading a resource
    public record UploadResult(
            ResourceResponse resource,
            boolean duplicate,
            BigDecimal creditsAwarded,
            BigDecimal totalCredits,
            String message
    ) {
    }

    // Upload a new study resource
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
            // Make sure the bytes really are an MP4 and not a renamed file.
            validateMp4Signature(file);
        } else {
            // Check document readability before storing the file.
            documentQualityService.validateDocument(file);
        }

        if (title == null || title.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Resource title is required"
            );
        }

        User user = userRepository.findByEmail(email)

                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found"
                ));
        Path destination = null;
        try {

            // STEP 1: Generate SHA-256 hash

            String fileHash =
                    duplicateDetectionService.generateFileHash(file);


            // STEP 2: Check whether this file already exists

            var existingResource =
                    resourceRepository.findByFileHash(fileHash);


            // STEP 3: Handle duplicate resource

            if (existingResource.isPresent()) {

                StudyResource existing = existingResource.get();

                // The original uploader gets nothing for re-uploading their own file.

                if (existing.getUploader().getId().equals(user.getId())) {

                    return new UploadResult(
                            toResponse(existing),
                            true,
                            BigDecimal.ZERO,
                            creditService.getBalance(email),
                            "You have already uploaded this file. No credits were added."
                    );
                }

                // Another student uploaded the same file: reward them with
                // reduced credits (see CreditPolicy). No second file is stored.

                Optional<Contribution> recorded =
                        contributionService.recordContributionIfAbsent(
                                existing.getId(),
                                user,
                                ContributionType.DUPLICATE_SOURCE
                        );

                if (recorded.isEmpty()) {

                    return new UploadResult(
                            toResponse(existing),
                            true,
                            BigDecimal.ZERO,
                            creditService.getBalance(email),
                            "You have already contributed to this resource. No credits were added."
                    );
                }

                BigDecimal awarded = recorded.get().getCreditsEarned();

                return new UploadResult(
                        toResponse(
                                existing,
                                awarded,
                                ContributionType.DUPLICATE_SOURCE.name()
                        ),
                        true,
                        awarded,
                        creditService.getBalance(email),
                        "This resource already exists, so it was not stored again. "
                                + "You earned " + formatCredits(awarded)
                                + " credits for contributing."
                );
            }


            // STEP 4: Create a new resource

            String originalFilename = Paths.get(

                    file.getOriginalFilename() == null
                            ? "uploaded-file"
                            : file.getOriginalFilename()

            ).getFileName().toString();


            String extension = getExtension(originalFilename);

            String storedFilename =
                    UUID.randomUUID() + "." + extension;


            // STEP 5: The file bytes are saved in the database in STEP 6.
            // Nothing is written to disk, so it works on hosts whose
            // disk is wiped on every restart.


            // STEP 6: Save resource details

            StudyResource resource = new StudyResource();

            resource.setTitle(title.trim());

            resource.setOriginalFilename(originalFilename);

            resource.setStoredFilename(storedFilename);

            // The bytes are in the resource_files table, not on disk.
            resource.setStoragePath("database");

            if (video) {
                // Do not trust the browser's content type for videos.
                resource.setContentType(VIDEO_CONTENT_TYPE);
            } else {
                resource.setContentType(

                        file.getContentType() == null
                                ? "application/octet-stream"
                                : file.getContentType()

                );
            }

            resource.setFileSize(file.getSize());

            resource.setFileHash(fileHash);

            resource.setDepartment(department);

            resource.setResourceType(type);

            resource.setSemester(semester);

            resource.setSubject(subject);

            resource.setDescription(description);

            resource.setUploader(user);


            StudyResource saved =
                    resourceRepository.save(resource);

            // Same transaction: if anything below fails, both rows roll back.
            resourceFileRepository.save(
                    new ResourceFileData(saved.getId(), file.getBytes())
            );


            // STEP 7: Record the original contributor and award credits

            Optional<Contribution> recorded =
                    contributionService.recordContributionIfAbsent(
                            saved.getId(),
                            user,
                            ContributionType.ORIGINAL
                    );

            BigDecimal awarded = recorded
                    .map(Contribution::getCreditsEarned)
                    .orElse(BigDecimal.ZERO);


            // STEP 8: Return newly created resource

            return new UploadResult(
                    toResponse(
                            saved,
                            awarded,
                            ContributionType.ORIGINAL.name()
                    ),
                    false,
                    awarded,
                    creditService.getBalance(email),
                    "Resource uploaded. You earned "
                            + formatCredits(awarded) + " credits."
            );

        } catch (IOException exception) {

            deleteStoredFile(destination);

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to store or process uploaded file",
                    exception
            );

        } catch (RuntimeException exception) {

            // Remove the stored file if database processing fails.
            deleteStoredFile(destination);

            throw exception;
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


    // Resources the logged-in user contributed to, with the credits earned.
    // Includes duplicate uploads (type DUPLICATE_SOURCE) and old uploads
    // made before the credit system existed (0 credits).

    @Transactional(readOnly = true)
    public List<ResourceResponse> getMyUploads(String email) {

        List<Contribution> mine =
                contributionService.getContributionsForStudent(email);

        Map<Long, StudyResource> resourcesById = resourceRepository
                .findAllById(
                        mine.stream()
                                .map(Contribution::getResourceId)
                                .toList()
                )
                .stream()
                .collect(Collectors.toMap(
                        StudyResource::getId,
                        Function.identity()
                ));

        List<ResourceResponse> result = new ArrayList<>();
        Set<Long> listed = new HashSet<>();

        for (Contribution contribution : mine) {

            StudyResource resource =
                    resourcesById.get(contribution.getResourceId());

            if (resource == null) {
                continue;
            }

            listed.add(resource.getId());

            result.add(toResponse(
                    resource,
                    contribution.getCreditsEarned(),
                    contribution.getContributionType().name()
            ));
        }

        // Old uploads that have no contribution row yet
        for (StudyResource resource : resourceRepository
                .findByUploader_EmailOrderByUploadedAtDesc(email)) {

            if (!listed.contains(resource.getId())) {

                result.add(toResponse(
                        resource,
                        BigDecimal.ZERO,
                        "ORIGINAL"
                ));
            }
        }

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


    // Delete a resource from the logged-in user's "My Uploads".
    //
    // - If the user uploaded the file (ORIGINAL): the file, the video
    //   bytes and every contribution to it are deleted.
    // - If the user only contributed a duplicate (DUPLICATE_SOURCE): only
    //   that user's contribution (and its credits) is removed. The file
    //   stays in the library because it belongs to the original uploader.

    @Transactional
    public void deleteResource(Long id, String email) {

        Optional<StudyResource> owned =
                resourceRepository.findByIdAndUploader_Email(id, email);

        if (owned.isEmpty()) {

            boolean removed =
                    contributionService.deleteStudentContribution(id, email);

            if (!removed) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Resource not found or you do not have permission"
                );
            }

            return;
        }

        StudyResource resource = owned.get();

        try {

            // Only old resources have a file on disk; new ones do nothing here.
            Files.deleteIfExists(resolveFilePath(resource));

        } catch (IOException exception) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to delete stored file",
                    exception
            );
        }

        // Remove the stored file bytes first.
        resourceFileRepository.deleteById(id);

        resourceRepository.delete(resource);

        // Credits earned from this resource are removed with it.
        contributionService.deleteByResourceId(id);
    }


    // Convert entity to API response (no credit information)

    private ResourceResponse toResponse(StudyResource resource) {
        return toResponse(resource, null, null);
    }


    // Convert entity to API response with the current user's credits

    private ResourceResponse toResponse(
            StudyResource resource,
            BigDecimal creditsEarned,
            String contributionType
    ) {

        String email = resource.getUploader().getEmail();
        String uploaderName = resource.getUploader().getName();

        ResourceResponse response = new ResourceResponse(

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

        response.setCreditsEarned(creditsEarned);
        response.setContributionType(contributionType);

        return response;
    }


    // 5.00 -> "5", 2.50 -> "2.5"

    private String formatCredits(BigDecimal credits) {
        return credits.stripTrailingZeros().toPlainString();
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

        String extension = filename == null ? "" : getExtension(filename);

        boolean isDocument = DOCUMENT_EXTENSIONS.contains(extension);
        boolean isVideo = VIDEO_EXTENSIONS.contains(extension);

        if (!isDocument && !isVideo) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Only PDF, PPT, PPTX, DOC, DOCX and MP4 files are allowed"
            );
        }

        long maxSize = isVideo ? MAX_VIDEO_SIZE : MAX_DOCUMENT_SIZE;

        if (file.getSize() > maxSize) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    isVideo
                            ? "Video size must not exceed 25 MB"
                            : "File size must not exceed 25 MB"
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