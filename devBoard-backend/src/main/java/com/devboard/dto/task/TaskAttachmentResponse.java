package com.devboard.dto.task;

import java.time.Instant;

public record TaskAttachmentResponse(Long id, String filename, long sizeBytes, Instant createdAt) {
}
