package com.devboard.dto.task;

public record TaskAttachmentDownloadResponse(String filename, byte[] content) {
}
