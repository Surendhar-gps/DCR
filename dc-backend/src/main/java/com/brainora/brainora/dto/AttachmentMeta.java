package com.brainora.brainora.dto;

// Attachment details WITHOUT the file bytes, so lists stay fast.
public record AttachmentMeta(
        Long id,
        Long questionId,
        Long answerId,
        String filename,
        long sizeBytes
) {
}
