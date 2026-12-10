package com.devboard.service;

import com.devboard.dto.task.TaskAttachmentDownloadResponse;
import com.devboard.dto.task.TaskAttachmentResponse;
import com.devboard.dto.task.UploadTaskAttachmentRequest;
import com.devboard.entity.Task;
import com.devboard.entity.TaskAttachment;
import com.devboard.entity.enums.ProjectRole;
import com.devboard.exception.ConflictException;
import com.devboard.exception.InvalidRequestException;
import com.devboard.exception.ResourceNotFoundException;
import com.devboard.mapper.TaskAttachmentMapper;
import com.devboard.repository.TaskAttachmentRepository;
import com.devboard.repository.TaskRepository;
import com.devboard.security.PermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TaskAttachmentService {

    private static final int MAX_ATTACHMENTS = 20;
    private static final int MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024;
    private static final int MAX_FILENAME_LENGTH = 255;

    private final TaskRepository taskRepository;
    private final TaskAttachmentRepository attachmentRepository;
    private final PermissionService permissionService;
    private final TaskAttachmentMapper attachmentMapper;

    @Transactional(readOnly = true)
    public List<TaskAttachmentResponse> list(Long taskId, Long userId) {
        requireReadableTask(taskId, userId);
        return attachmentRepository.listByTaskId(taskId);
    }

    @Transactional(readOnly = true)
    public TaskAttachmentDownloadResponse download(Long taskId, Long attachmentId, Long userId) {
        requireReadableTask(taskId, userId);
        return attachmentRepository.findDownload(taskId, attachmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Anexo não encontrado"));
    }

    @Transactional
    public TaskAttachmentResponse upload(Long taskId, UploadTaskAttachmentRequest request, Long userId) {
        Task task = requireEditableTask(taskId, userId);
        byte[] content = request.content();
        if (content.length == 0 || content.length > MAX_FILE_SIZE_BYTES) {
            throw new InvalidRequestException("O anexo deve ter conteúdo e no máximo 10 MB");
        }
        String filename = validateFilename(request.filename());
        if (attachmentRepository.countByTaskId(taskId) >= MAX_ATTACHMENTS) {
            throw new ConflictException("A tarefa já atingiu o limite de 20 anexos");
        }

        TaskAttachment attachment = new TaskAttachment();
        attachment.setTask(task);
        attachment.setFilename(filename);
        attachment.setSizeBytes(content.length);
        attachment.setContent(content);
        return attachmentMapper.toResponse(attachmentRepository.save(attachment));
    }

    @Transactional
    public void delete(Long taskId, Long attachmentId, Long userId) {
        requireEditableTask(taskId, userId);
        if (attachmentRepository.deleteAttachment(taskId, attachmentId) == 0) {
            throw new ResourceNotFoundException("Anexo não encontrado");
        }
    }

    private void requireReadableTask(Long taskId, Long userId) {
        Task task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Tarefa não encontrada"));
        permissionService.requireRole(task.resolveProjectId(), userId, ProjectRole.VIEWER);
        permissionService.requireActiveBoard(task.getColumn().getBoard());
    }

    private Task requireEditableTask(Long taskId, Long userId) {
        Task task = taskRepository.findLockedById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Tarefa não encontrada"));
        permissionService.requireTaskEditable(task, userId);
        permissionService.requireActiveBoard(task.getColumn().getBoard());
        if (Boolean.TRUE.equals(task.getArchived())) {
            throw new ConflictException("Tarefa arquivada");
        }
        return task;
    }

    private String validateFilename(String originalFilename) {
        if (originalFilename == null) {
            throw new InvalidRequestException("Nome do arquivo é obrigatório");
        }
        String path = originalFilename.replace('\\', '/');
        String filename = path.substring(path.lastIndexOf('/') + 1).replaceAll("\\p{Cntrl}", "").strip();
        if (filename.isEmpty() || filename.equals(".") || filename.equals("..") || filename.length() > MAX_FILENAME_LENGTH) {
            throw new InvalidRequestException("Nome de arquivo inválido");
        }
        return filename;
    }
}
