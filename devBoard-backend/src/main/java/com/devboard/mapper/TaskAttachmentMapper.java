package com.devboard.mapper;

import com.devboard.dto.task.TaskAttachmentResponse;
import com.devboard.entity.TaskAttachment;
import org.springframework.stereotype.Component;

@Component
public class TaskAttachmentMapper {

    public TaskAttachmentResponse toResponse(TaskAttachment attachment) {
        return new TaskAttachmentResponse(attachment.getId(), attachment.getFilename(),
                attachment.getSizeBytes(), attachment.getCreatedAt());
    }
}
