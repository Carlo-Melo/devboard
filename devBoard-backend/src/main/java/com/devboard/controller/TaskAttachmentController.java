package com.devboard.controller;

import com.devboard.dto.task.TaskAttachmentResponse;
import com.devboard.dto.task.UploadTaskAttachmentRequest;
import com.devboard.security.SecurityUser;
import com.devboard.service.TaskAttachmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/tasks/{taskId}/attachments")
@RequiredArgsConstructor
public class TaskAttachmentController {

    private final TaskAttachmentService attachmentService;

    @GetMapping
    public List<TaskAttachmentResponse> list(@PathVariable Long taskId,
                                              @AuthenticationPrincipal SecurityUser user) {
        return attachmentService.list(taskId, user.getId());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<TaskAttachmentResponse> upload(@PathVariable Long taskId,
                                                         @RequestParam("file") MultipartFile file,
                                                         @AuthenticationPrincipal SecurityUser user) throws IOException {
        var request = new UploadTaskAttachmentRequest(file.getOriginalFilename(), file.getBytes());
        return ResponseEntity.status(HttpStatus.CREATED).body(attachmentService.upload(taskId, request, user.getId()));
    }

    @GetMapping("/{attachmentId}")
    public ResponseEntity<byte[]> download(@PathVariable Long taskId, @PathVariable Long attachmentId,
                                           @AuthenticationPrincipal SecurityUser user) {
        var attachment = attachmentService.download(taskId, attachmentId, user.getId());
        var disposition = ContentDisposition.attachment().filename(attachment.filename(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(attachment.content());
    }

    @DeleteMapping("/{attachmentId}")
    public ResponseEntity<Void> delete(@PathVariable Long taskId, @PathVariable Long attachmentId,
                                      @AuthenticationPrincipal SecurityUser user) {
        attachmentService.delete(taskId, attachmentId, user.getId());
        return ResponseEntity.noContent().build();
    }
}
