package com.devboard.service.github;

import com.devboard.async.IssueCreationWorker;
import com.devboard.async.GithubEventListener;
import com.devboard.dto.board.LinkGithubRequest;
import com.devboard.dto.project.CreateProjectRequest;
import com.devboard.dto.task.CreateTaskRequest;
import com.devboard.entity.*;
import com.devboard.entity.enums.*;
import com.devboard.repository.*;
import com.devboard.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.UUID;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Uses PostgreSQL and a mocked GitHub client; no GitHub resources are created. */
@SpringBootTest(properties = {"github.webhook-secret=test", "logging.level.org.hibernate.SQL=WARN"})
class IssueCreationIntegrationTest {
    @Autowired UserRepository users; @Autowired BoardRepository boards; @Autowired GithubIssueCreationRepository operations;
    @Autowired ProjectService projects; @Autowired BoardService boardService; @Autowired TaskService tasks;
    @Autowired BoardGithubService github; @Autowired IssueCreationService issues; @Autowired GithubEventProcessor processor;
    @Autowired TransactionTemplate transaction; @Autowired ObjectMapper json;
    @MockBean GithubRepositoryClient client; @MockBean IssueCreationWorker worker;
    @MockBean GithubEventListener listener;
    User owner; Long boardId; Long repositoryId; Long backlogId;

    @BeforeEach void setup() {
        String suffix = UUID.randomUUID().toString().substring(0, 10);
        owner = new User(); owner.setUsername("issue-" + suffix); owner.setEmail(suffix + "@example.com");
        owner.setEmailVerified(true); owner.setGithubLinkVerified(true); owner.setPassword("hash"); owner.setGithubToken("fake-token"); owner = users.save(owner);
        CreateProjectRequest request = new CreateProjectRequest(); request.setName("Projeto " + suffix);
        boardId = projects.create(request, owner.getId()).getBoards().get(0).getId(); repositoryId = 900000L + boardId;
        when(client.repository("fake-token", repositoryId)).thenReturn(new GithubRepositoryClient.RepositoryData(repositoryId, "org", "repo", "org/repo", null, "https://github.com/org/repo", "main", true, false));
        LinkGithubRequest link = new LinkGithubRequest(); link.setGithubRepoId(repositoryId); github.link(boardId, link, owner.getId());
        backlogId = boardService.getBoardView(boardId, owner.getId()).getColumns().stream()
                .filter(c -> "BACKLOG".equals(c.getRole())).findFirst().orElseThrow().getId();
    }

    private Long create(TaskType type) {
        CreateTaskRequest request = new CreateTaskRequest(); request.setColumnId(backlogId); request.setTitle("Título agendado"); request.setDescription("Descrição agendada"); request.setType(type);
        var response = tasks.create(request, owner.getId());
        assertThat(response.getGithubIssueCreationStatus()).isEqualTo("PENDING");
        return response.getId();
    }
    @Test void criaOperacaoDuravelParaTodosOsTipos() {
        for (TaskType type : TaskType.values()) {
            Long id = create(type);
            GithubIssueCreation op = operations.findByTaskId(id).orElseThrow();
            assertThat(op.getStatus()).isEqualTo(IssueCreationStatus.PENDING);
            assertThat(op.getRepositoryId()).isEqualTo(repositoryId);
            assertThat(op.getTitle()).isEqualTo("Título agendado");
        }
    }
    @Test void webhookAntesDaRespostaVinculaTarefaOriginalSemDuplicar() throws Exception {
        Long taskId = create(TaskType.OTHER); GithubIssueCreation op = operations.findByTaskId(taskId).orElseThrow();
        assertThat(issues.claim(op.getId())).isNotNull();
        var issue = json.readTree("{\"id\":98765,\"number\":73,\"html_url\":\"https://github.com/org/repo/issues/73\",\"state\":\"open\",\"body\":\"<!-- devboard-issue:" + op.getMarker() + " -->\"}");
        transaction.executeWithoutResult(status -> processor.issue(boards.findLockedById(boardId).orElseThrow(), issue, "opened"));
        issues.complete(op.getId(), issue);
        var result = tasks.getById(taskId, owner.getId());
        assertThat(result.getGithubIssueId()).isEqualTo(98765L); assertThat(result.getGithubIssueNumber()).isEqualTo(73);
        assertThat(result.getGithubIssueCreationStatus()).isEqualTo("LINKED");
        assertThat(operations.findByTaskId(taskId).orElseThrow().getStatus()).isEqualTo(IssueCreationStatus.LINKED);
    }
    @Test void resultadoIncertoNaoPermiteNovaRequisicao() {
        Long taskId = create(TaskType.DEV); GithubIssueCreation op = operations.findByTaskId(taskId).orElseThrow();
        issues.claim(op.getId()); issues.uncertain(op.getId());
        assertThat(tasks.getById(taskId, owner.getId()).getGithubIssueCreationStatus()).isEqualTo("RECONCILIATION_REQUIRED");
        assertThatThrownBy(() -> transaction.executeWithoutResult(s -> issues.requireNoActiveOperation(op.getTask())))
                .isInstanceOf(com.devboard.exception.ConflictException.class);
    }
    @Test void concorrenciaSomenteUmProcessadorReservaOperacao() throws Exception {
        Long taskId = create(TaskType.DEV); Long operationId = operations.findByTaskId(taskId).orElseThrow().getId();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<IssueCreationService.Request> claim = () -> { start.await(); return issues.claim(operationId); };
            var first = executor.submit(claim); var second = executor.submit(claim); start.countDown();
            assertThat(java.util.stream.Stream.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)).filter(java.util.Objects::nonNull).count()).isEqualTo(1);
        } finally { executor.shutdownNow(); }
    }
    @Test void rollbackDaTarefaDescartaOperacao() {
        Long id = transaction.execute(status -> {
            Long taskId = create(TaskType.OTHER);
            status.setRollbackOnly();
            return taskId;
        });
        assertThat(operations.findByTaskId(id)).isEmpty();
    }
    @Test void colunaDiferenteDoBacklogNaoAgenda() {
        Long columnId = boardService.getBoardView(boardId, owner.getId()).getColumns().stream()
                .filter(c -> "TODO".equals(c.getRole())).findFirst().orElseThrow().getId();
        CreateTaskRequest request = new CreateTaskRequest(); request.setColumnId(columnId); request.setTitle("Outra coluna");
        var result = tasks.create(request, owner.getId());
        assertThat(result.getGithubIssueCreationStatus()).isEqualTo("NOT_REQUESTED");
        assertThat(operations.findByTaskId(result.getId())).isEmpty();
    }
    @Test void suspensaoAntesDoEnvioCancelaSemUsarCliente() {
        Long taskId = create(TaskType.DEV); Long operationId = operations.findByTaskId(taskId).orElseThrow().getId();
        transaction.executeWithoutResult(s -> boards.findById(boardId).orElseThrow().setGithubReauthRequired(true));
        assertThat(issues.claim(operationId)).isNull();
        assertThat(operations.findById(operationId).orElseThrow().getStatus()).isEqualTo(IssueCreationStatus.CANCELLED);
        verify(client, never()).createIssue(anyString(), anyLong(), anyString(), anyString());
    }
}
