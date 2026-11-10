package com.devboard.repository;

import com.devboard.entity.ProjectInvite;
import com.devboard.entity.enums.InviteStatus;
import com.devboard.entity.enums.InviteType;
import com.devboard.entity.enums.ProjectRole;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProjectInviteRepository extends JpaRepository<ProjectInvite, Long> {

    @EntityGraph(attributePaths = {"project", "invitedBy"})
    Optional<ProjectInvite> findByToken(String token);

    @EntityGraph(attributePaths = {"project", "invitedBy"})
    Optional<ProjectInvite> findByIdAndProjectId(Long id, Long projectId);

    @EntityGraph(attributePaths = {"invitedBy"})
    List<ProjectInvite> findByProjectIdAndStatusOrderByCreatedAtDesc(Long projectId, InviteStatus status);

    @EntityGraph(attributePaths = {"invitedBy"})
    List<ProjectInvite> findByProjectIdOrderByCreatedAtDesc(Long projectId);

    @Query(value = "select * from project_invites where project_id = :projectId and type = :#{#type.name()} " +
            "and lower(btrim(email)) = lower(btrim(:email)) and status = :#{#status.name()} order by created_at desc limit 1", nativeQuery = true)
    Optional<ProjectInvite> findFirstByProjectIdAndTypeAndEmailIgnoreCaseAndStatusOrderByCreatedAtDesc(
            @Param("projectId") Long projectId, @Param("type") InviteType type, @Param("email") String email, @Param("status") InviteStatus status);

    Optional<ProjectInvite> findFirstByProjectIdAndTypeAndRoleAndStatusOrderByCreatedAtDesc(
            Long projectId, InviteType type, ProjectRole role, InviteStatus status);
}
