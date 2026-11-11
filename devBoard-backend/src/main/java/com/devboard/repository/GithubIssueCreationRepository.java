package com.devboard.repository;

import com.devboard.entity.GithubIssueCreation;
import com.devboard.entity.enums.IssueCreationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface GithubIssueCreationRepository extends JpaRepository<GithubIssueCreation, Long> {
    Optional<GithubIssueCreation> findByTaskId(Long taskId);
    @Query("select o.id from GithubIssueCreation o where o.marker = :marker and o.boardId = :boardId and o.repositoryId = :repositoryId and o.generation = :generation")
    Optional<Long> findIdByMarkerAndBoardIdAndRepositoryIdAndGeneration(@Param("marker") String marker, @Param("boardId") Long boardId, @Param("repositoryId") Long repositoryId, @Param("generation") long generation);
    @Query("select o.boardId from GithubIssueCreation o where o.id = :id")
    Optional<Long> findBoardId(@Param("id") Long id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from GithubIssueCreation o where o.id = :id")
    Optional<GithubIssueCreation> findLocked(@Param("id") Long id);
    List<GithubIssueCreation> findTop100ByStatusOrderByUpdatedAtAsc(IssueCreationStatus status);
    @Query("select o.id from GithubIssueCreation o where o.status = com.devboard.entity.enums.IssueCreationStatus.PENDING and (o.nextAttemptAt is null or o.nextAttemptAt <= :now) order by o.updatedAt")
    List<Long> findReady(@Param("now") java.time.LocalDateTime now, org.springframework.data.domain.Pageable page);
}
