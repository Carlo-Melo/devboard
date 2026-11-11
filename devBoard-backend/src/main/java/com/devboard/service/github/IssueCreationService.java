package com.devboard.service.github;

import com.devboard.entity.*;
import com.devboard.entity.enums.*;
import com.devboard.event.*;
import com.devboard.exception.ConflictException;
import com.devboard.repository.*;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

@Service @RequiredArgsConstructor
public class IssueCreationService {
    private final GithubIssueCreationRepository operations;
    private final BoardRepository boards;
    private final TaskRepository tasks;
    private final ApplicationEventPublisher events;
    private static final Pattern MARKER = Pattern.compile("<!-- devboard-issue:([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}) -->");

    public record Request(Long id, Long repositoryId, String token, String title, String body) {
        @Override public String toString() { return "IssueCreationRequest[id=" + id + "]"; }
    }
    public record Search(Long id, Long repositoryId, String token, String marker) {
        @Override public String toString() { return "IssueCreationSearch[id=" + id + "]"; }
    }

    /** Called inside the transaction that creates the task. */
    public void schedule(Task task, Long actorId) {
        createOperation(task, actorId, IssueCreationStatus.PENDING);
    }

    public void unavailable(Task task, Long actorId) {
        createOperation(task, actorId, IssueCreationStatus.CANCELLED);
    }

    private void createOperation(Task task, Long actorId, IssueCreationStatus status) {
        Board b = task.getColumn().getBoard();
        GithubIssueCreation op = operations.findByTaskId(task.getId()).orElseGet(GithubIssueCreation::new);
        if (op.getId() != null && op.getStatus() != IssueCreationStatus.FAILED && op.getStatus() != IssueCreationStatus.CANCELLED)
            throw new ConflictException("Já existe uma criação de issue pendente ou que exige conciliação.");
        op.setTask(task); op.setMarker(UUID.randomUUID().toString()); op.setBoardId(b.getId());
        op.setRepositoryId(b.getGithubRepoId()); op.setGeneration(b.getGithubGeneration()); op.setActorId(actorId);
        op.setRepositoryName(b.getGithubRepoOwner() + "/" + b.getGithubRepoName());
        op.setRemoteIssueId(null); op.setRemoteIssueNumber(null); op.setRemoteIssueUrl(null);
        op.setTitle(task.getTitle()); op.setDescription(task.getDescription()); op.setStatus(status);
        op.setAttempts(0); op.setNextAttemptAt(null);
        op.setUpdatedAt(LocalDateTime.now()); operations.saveAndFlush(op);
        if (status == IssueCreationStatus.PENDING) events.publishEvent(new IssueCreationEvent(op.getId()));
    }

    public void requireNoActiveOperation(Task task) {
        if (task.getId() == null) return;
        operations.findByTaskId(task.getId()).ifPresent(op -> {
            if (op.getStatus() == IssueCreationStatus.PENDING || op.getStatus() == IssueCreationStatus.IN_PROGRESS || op.getStatus() == IssueCreationStatus.RECONCILIATION_REQUIRED)
                throw new ConflictException("A criação de issue está pendente ou exige conciliação.");
        });
    }

    @Transactional
    public Request claim(Long id) {
        Long boardId = operations.findBoardId(id).orElse(null);
        if (boardId == null) return null;
        Board b = boards.findLockedById(boardId).orElse(null);
        GithubIssueCreation op = operations.findLocked(id).orElse(null);
        if (op == null || op.getStatus() != IssueCreationStatus.PENDING) return null;
        if (op.getNextAttemptAt() != null && op.getNextAttemptAt().isAfter(LocalDateTime.now())) return null;
        Task t = tasks.findLockedById(op.getTask().getId()).orElse(null);
        if (!valid(b, op) || t == null || !Objects.equals(t.getColumn().getBoard().getId(), op.getBoardId())
                || Boolean.TRUE.equals(t.getArchived()) || t.getGithubIssueId() != null) {
            setStatus(op, IssueCreationStatus.CANCELLED); return null;
        }
        if (b.getGithubUser() == null || b.getGithubUser().getGithubToken() == null) {
            setStatus(op, IssueCreationStatus.FAILED); return null;
        }
        setStatus(op, IssueCreationStatus.IN_PROGRESS);
        op.setAttempts(op.getAttempts() + 1); op.setNextAttemptAt(null);
        String body = (op.getDescription() == null || op.getDescription().isBlank() ? "" : op.getDescription() + "\n\n")
                + "<!-- devboard-issue:" + op.getMarker() + " -->";
        return new Request(id, op.getRepositoryId(), b.getGithubUser().getGithubToken(), op.getTitle(), body);
    }

    @Transactional
    public void uncertain(Long id) {
        operations.findLocked(id).filter(o -> o.getStatus() == IssueCreationStatus.IN_PROGRESS)
                .ifPresent(o -> setStatus(o, IssueCreationStatus.RECONCILIATION_REQUIRED));
    }

    @Transactional
    public void failed(Long id) {
        operations.findLocked(id).filter(o -> o.getStatus() == IssueCreationStatus.IN_PROGRESS)
                .ifPresent(o -> setStatus(o, IssueCreationStatus.FAILED));
    }

    @Transactional
    public void authenticationFailed(Long id) {
        Long boardId = operations.findBoardId(id).orElse(null);
        if (boardId == null) return;
        Board b = boards.findLockedById(boardId).orElse(null);
        GithubIssueCreation op = operations.findLocked(id).orElse(null);
        if (op == null || op.getStatus() != IssueCreationStatus.IN_PROGRESS) return;
        if (valid(b, op)) b.setGithubReauthRequired(true);
        setStatus(op, IssueCreationStatus.FAILED);
    }

    @Transactional
    public void rateLimited(Long id, long retryAfterSeconds) {
        operations.findLocked(id).filter(o -> o.getStatus() == IssueCreationStatus.IN_PROGRESS).ifPresent(o -> {
            if (o.getAttempts() >= 3) setStatus(o, IssueCreationStatus.FAILED);
            else {
                setStatus(o, IssueCreationStatus.PENDING);
                o.setNextAttemptAt(LocalDateTime.now().plusSeconds(Math.max(retryAfterSeconds, 60L * o.getAttempts())));
            }
        });
    }

    @Transactional
    public void finishSearch(Long id) {
        operations.findLocked(id).filter(o -> o.getStatus() == IssueCreationStatus.RECONCILIATION_REQUIRED)
                .ifPresent(o -> o.setUpdatedAt(LocalDateTime.now()));
    }

    @Transactional(readOnly = true)
    public Search search(Long id) {
        GithubIssueCreation op = operations.findById(id).orElse(null);
        if (op == null || op.getStatus() != IssueCreationStatus.RECONCILIATION_REQUIRED) return null;
        Board b = boards.findById(op.getBoardId()).orElse(null);
        if (!valid(b, op) || b.getGithubUser() == null || b.getGithubUser().getGithubToken() == null) return null;
        return new Search(id, op.getRepositoryId(), b.getGithubUser().getGithubToken(), op.getMarker());
    }

    @Transactional
    public void reconcileSearch(Long id, JsonNode issue) {
        Long boardId = operations.findBoardId(id).orElse(null);
        if (boardId == null) return;
        Board b = boards.findLockedById(boardId).orElse(null);
        GithubIssueCreation op = operations.findLocked(id).orElse(null);
        if (op != null && valid(b, op)) reconcile(b, issue);
    }

    @Transactional
    public void complete(Long id, JsonNode issue) {
        Long boardId = operations.findBoardId(id).orElse(null);
        if (boardId == null) return;
        Board b = boards.findLockedById(boardId).orElse(null);
        GithubIssueCreation op = operations.findLocked(id).orElse(null);
        if (op == null || op.getStatus() == IssueCreationStatus.LINKED) return;
        if (issue != null && issue.path("id").asLong() > 0) {
            op.setRemoteIssueId(issue.path("id").asLong()); op.setRemoteIssueNumber(issue.path("number").asInt());
            op.setRemoteIssueUrl(issue.path("html_url").asText(null));
        }
        if (!valid(b, op)) { setStatus(op, IssueCreationStatus.RECONCILIATION_REQUIRED); return; }
        attach(b, op, issue);
    }

    /** Board is locked by the webhook/import caller. */
    public boolean reconcile(Board b, JsonNode issue) {
        var matcher = MARKER.matcher(issue.path("body").asText(""));
        if (!matcher.find()) return false;
        var found = operations.findIdByMarkerAndBoardIdAndRepositoryIdAndGeneration(matcher.group(1), b.getId(), b.getGithubRepoId(), b.getGithubGeneration());
        if (found.isEmpty()) return false;
        GithubIssueCreation op = operations.findLocked(found.get()).orElseThrow();
        if (op.getStatus() != IssueCreationStatus.IN_PROGRESS && op.getStatus() != IssueCreationStatus.RECONCILIATION_REQUIRED && op.getStatus() != IssueCreationStatus.LINKED) return false;
        boolean alreadyLinked = op.getStatus() == IssueCreationStatus.LINKED;
        attach(b, op, issue);
        return !alreadyLinked;
    }

    public String visibleBody(Board b, String body) {
        if (body == null) return null;
        var matcher = MARKER.matcher(body);
        if (!matcher.find() || operations.findIdByMarkerAndBoardIdAndRepositoryIdAndGeneration(
                matcher.group(1), b.getId(), b.getGithubRepoId(), b.getGithubGeneration()).isEmpty()) return body;
        String prefix = body.substring(0, matcher.start());
        if (prefix.endsWith("\n\n")) prefix = prefix.substring(0, prefix.length() - 2);
        String visible = prefix + body.substring(matcher.end());
        return visible.isEmpty() ? null : visible;
    }

    private void attach(Board b, GithubIssueCreation op, JsonNode issue) {
        long issueId = issue.path("id").asLong(); int number = issue.path("number").asInt(); String url = issue.path("html_url").asText();
        if (issueId <= 0 || number <= 0 || url.isBlank()) { setStatus(op, IssueCreationStatus.RECONCILIATION_REQUIRED); return; }
        Task t = tasks.findLockedById(op.getTask().getId()).orElseThrow();
        if (!Objects.equals(t.getColumn().getBoard().getId(), b.getId()) || (t.getGithubIssueId() != null && !Objects.equals(t.getGithubIssueId(), issueId)) ||
                tasks.findByColumnBoardIdAndGithubIssueId(b.getId(), issueId).filter(other -> !other.getId().equals(t.getId())).isPresent()) {
            setStatus(op, IssueCreationStatus.RECONCILIATION_REQUIRED); return;
        }
        boolean first = op.getStatus() != IssueCreationStatus.LINKED;
        t.setGithubIssueId(issueId); t.setGithubIssueNumber(number); t.setGithubIssueUrl(url);
        String state = issue.path("state").asText("");
        if (state.equalsIgnoreCase("open") || state.equalsIgnoreCase("closed")) t.setGithubIssueState(state.toUpperCase(java.util.Locale.ROOT));
        setStatus(op, IssueCreationStatus.LINKED);
        if (first) {
            events.publishEvent(new TaskActivityEvent(t, op.getActorId(), TaskActivityType.GITHUB_ISSUE_LINKED, "Issue criada no GitHub"));
            if (b.getGithubUser() != null) events.publishEvent(new GithubJobEvent("LABELS", b.getId(), b.getGithubRepoId(), b.getGithubUser().getId(), null, t.getId(), null, b.getGithubGeneration()));
        }
    }
    private boolean valid(Board b, GithubIssueCreation op) {
        return b != null && !Boolean.TRUE.equals(b.getArchived()) && !Boolean.TRUE.equals(b.getProject().getArchived()) && !b.isGithubReauthRequired()
                && Objects.equals(b.getGithubRepoId(), op.getRepositoryId()) && b.getGithubGeneration() == op.getGeneration();
    }
    private void setStatus(GithubIssueCreation op, IssueCreationStatus status) { op.setStatus(status); op.setUpdatedAt(LocalDateTime.now()); }
}
