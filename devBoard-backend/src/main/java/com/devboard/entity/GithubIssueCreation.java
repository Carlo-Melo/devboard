package com.devboard.entity;

import com.devboard.entity.enums.IssueCreationStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity
@Table(name = "github_issue_creations")
@Getter @Setter
public class GithubIssueCreation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_id", nullable = false, unique = true)
    private Task task;
    @Column(nullable = false, unique = true, length = 36)
    private String marker;
    @Column(nullable = false) private Long boardId;
    @Column(nullable = false) private Long repositoryId;
    private String repositoryName;
    private Long remoteIssueId;
    private Integer remoteIssueNumber;
    @Column(length = 2048) private String remoteIssueUrl;
    @Column(nullable = false) private long generation;
    @Column(nullable = false) private Long actorId;
    @Column(nullable = false) private String title;
    @Column(columnDefinition = "TEXT") private String description;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 32)
    private IssueCreationStatus status;
    @Column(nullable = false) private LocalDateTime updatedAt;
    @Column(nullable = false) private int attempts;
    private LocalDateTime nextAttemptAt;
}
