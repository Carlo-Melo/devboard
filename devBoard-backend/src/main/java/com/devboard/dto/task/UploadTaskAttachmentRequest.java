package com.devboard.dto.task;

public record UploadTaskAttachmentRequest(String filename, byte[] content) {
}
