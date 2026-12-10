package com.devboard.service;

import com.devboard.dto.task.TaskAttachmentDownloadResponse;
import com.devboard.dto.task.UploadTaskAttachmentRequest;
import com.devboard.entity.Board;
import com.devboard.entity.BoardColumn;
import com.devboard.entity.Project;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskAttachmentServiceTest {

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private TaskAttachmentRepository attachmentRepository;

    @Mock
    private PermissionService permissionService;

    private TaskAttachmentService service;
    private Task task;

    @BeforeEach
    void setUp() {
        Project project = new Project();
        project.setId(20L);
        Board board = new Board();
        board.setProject(project);
        BoardColumn column = new BoardColumn();
        column.setBoard(board);
        task = new Task();
        task.setId(4L);
        task.setColumn(column);
        service = new TaskAttachmentService(taskRepository, attachmentRepository, permissionService,
                new TaskAttachmentMapper());
    }

    @Test
    void upload_deveSalvarArquivoEMetadadosComNomeSeguro() {
        byte[] content = {1, 2, 3};
        when(taskRepository.findLockedById(4L)).thenReturn(Optional.of(task));
        when(attachmentRepository.save(any())).thenAnswer(invocation -> {
            TaskAttachment attachment = invocation.getArgument(0);
            assertThat(attachment.getTask()).isSameAs(task);
            assertThat(attachment.getContent()).containsExactly(content);
            attachment.setId(19L);
            attachment.setCreatedAt(Instant.EPOCH);
            return attachment;
        });

        var result = service.upload(4L, new UploadTaskAttachmentRequest("C:\\docs\\relatório.pdf", content), 7L);

        assertThat(result.id()).isEqualTo(19L);
        assertThat(result.filename()).isEqualTo("relatório.pdf");
        assertThat(result.sizeBytes()).isEqualTo(3);
        verify(permissionService).requireTaskEditable(task, 7L);
    }

    @Test
    void upload_deveRejeitarArquivoVazio() {
        when(taskRepository.findLockedById(4L)).thenReturn(Optional.of(task));

        assertThatThrownBy(() -> service.upload(4L, new UploadTaskAttachmentRequest("vazio.txt", new byte[0]), 7L))
                .isInstanceOf(InvalidRequestException.class);
        verifyNoInteractions(attachmentRepository);
    }

    @Test
    void upload_deveRejeitarQuandoAtingirLimiteDeAnexos() {
        when(taskRepository.findLockedById(4L)).thenReturn(Optional.of(task));
        when(attachmentRepository.countByTaskId(4L)).thenReturn(20L);

        assertThatThrownBy(() -> service.upload(4L, new UploadTaskAttachmentRequest("arquivo.pdf", new byte[]{1}), 7L))
                .isInstanceOf(ConflictException.class);
        verify(attachmentRepository, never()).save(any());
    }

    @Test
    void upload_deveVerificarPermissaoAntesDeSalvar() {
        when(taskRepository.findLockedById(4L)).thenReturn(Optional.of(task));
        doThrow(new AccessDeniedException("sem permissão")).when(permissionService).requireTaskEditable(task, 7L);

        assertThatThrownBy(() -> service.upload(4L, new UploadTaskAttachmentRequest("arquivo.pdf", new byte[]{1}), 7L))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(attachmentRepository);
    }

    @Test
    void download_deveDisponibilizarAnexoAoMembroDoProjeto() {
        var download = new TaskAttachmentDownloadResponse("arquivo.pdf", new byte[]{1});
        when(taskRepository.findById(4L)).thenReturn(Optional.of(task));
        when(attachmentRepository.findDownload(4L, 19L)).thenReturn(Optional.of(download));

        assertThat(service.download(4L, 19L, 7L)).isSameAs(download);
        verify(permissionService).requireRole(20L, 7L, ProjectRole.VIEWER);
    }

    @Test
    void delete_deveRejeitarAnexoDeOutraTarefa() {
        when(taskRepository.findLockedById(4L)).thenReturn(Optional.of(task));

        assertThatThrownBy(() -> service.delete(4L, 19L, 7L)).isInstanceOf(ResourceNotFoundException.class);
        verify(attachmentRepository).deleteAttachment(4L, 19L);
    }
}
