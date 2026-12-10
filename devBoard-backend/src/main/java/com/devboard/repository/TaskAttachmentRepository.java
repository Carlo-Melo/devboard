package com.devboard.repository;

import com.devboard.dto.task.TaskAttachmentDownloadResponse;
import com.devboard.dto.task.TaskAttachmentResponse;
import com.devboard.entity.TaskAttachment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TaskAttachmentRepository extends JpaRepository<TaskAttachment, Long> {

    @Query("""
            SELECT new com.devboard.dto.task.TaskAttachmentResponse(a.id, a.filename, a.sizeBytes, a.createdAt)
            FROM TaskAttachment a WHERE a.task.id = :taskId ORDER BY a.id
            """)
    List<TaskAttachmentResponse> listByTaskId(@Param("taskId") Long taskId);

    @Query("""
            SELECT new com.devboard.dto.task.TaskAttachmentDownloadResponse(a.filename, a.content)
            FROM TaskAttachment a WHERE a.task.id = :taskId AND a.id = :attachmentId
            """)
    Optional<TaskAttachmentDownloadResponse> findDownload(
            @Param("taskId") Long taskId, @Param("attachmentId") Long attachmentId);

    long countByTaskId(Long taskId);

    @Modifying
    @Query("DELETE FROM TaskAttachment a WHERE a.task.id = :taskId AND a.id = :attachmentId")
    int deleteAttachment(@Param("taskId") Long taskId, @Param("attachmentId") Long attachmentId);
}
