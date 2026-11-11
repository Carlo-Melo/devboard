package com.devboard.service.github;

import com.devboard.dto.board.LinkGithubRequest;
import com.devboard.dto.project.CreateProjectRequest;
import com.devboard.dto.task.CreateTaskRequest;
import com.devboard.entity.User;
import com.devboard.repository.UserRepository;
import com.devboard.service.BoardService;
import com.devboard.service.ProjectService;
import com.devboard.service.TaskService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "github.webhook-auto-register=false", "github.webhook-secret=cli-test-secret",
        "app.github.cleanup-enabled=false", "logging.level.org.hibernate.SQL=WARN"
})
@AutoConfigureMockMvc
class GithubCliIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired ProjectService projects;
    @Autowired BoardService boards;
    @Autowired TaskService tasks;
    @Autowired BoardGithubService github;
    @MockBean GithubRepositoryClient client;
    Long boardId, repoId, taskId, ownerId;

    @BeforeEach void setup() {
        String suffix = UUID.randomUUID().toString();
        User user = new User();
        user.setUsername("cli-" + suffix); user.setEmail(suffix + "@example.com");
        user.setEmailVerified(true); user.setGithubLinkVerified(true); user.setGithubToken("cli-test-token");
        ownerId = users.save(user).getId();
        CreateProjectRequest project = new CreateProjectRequest(); project.setName("CLI " + suffix);
        boardId = projects.create(project, ownerId).getBoards().get(0).getId(); repoId = 900000L + boardId;
        when(client.repository("cli-test-token", repoId)).thenReturn(new GithubRepositoryClient.RepositoryData(
                repoId, "org", "repo", "org/repo", null, "https://github.com/org/repo", "main", true, false));
        LinkGithubRequest link = new LinkGithubRequest(); link.setGithubRepoId(repoId);
        github.link(boardId, link, ownerId);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(jdbc.queryForObject("SELECT last_sync_at IS NOT NULL FROM boards WHERE id=?", Boolean.class, boardId)).isTrue());
        verify(client, never()).registerHook(anyString(), anyLong(), anyString(), anyString());
        CreateTaskRequest task = new CreateTaskRequest(); task.setTitle("Teste CLI");
        task.setColumnId(boards.getBoardView(boardId, ownerId).getColumns().get(0).getId());
        taskId = tasks.create(task, ownerId).getId();
    }

    @Test void pushAssinado_deveMoverNoProcessamentoAssincronoERegistrarUmaUnicaEntrega() throws Exception {
        String delivery = UUID.randomUUID().toString();
        byte[] payload = pushPayload("Teste #" + taskId);

        send(delivery, payload, signature(payload));
        send(delivery, payload, signature(payload));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(tasks.getById(taskId, ownerId).getColumnName()).isEqualTo("In Progress");
            assertThat(jdbc.queryForObject("SELECT status FROM github_deliveries WHERE id=?", String.class, delivery)).isEqualTo("PROCESSED");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM task_activities WHERE task_id=? AND type='COMMIT_RECEIVED'", Integer.class, taskId)).isEqualTo(1);
            String metadata = jdbc.queryForObject("SELECT metadata FROM task_activities WHERE task_id=? AND type='COMMIT_RECEIVED'", String.class, taskId);
            assertThat(metadata).contains("Teste #" + taskId, "Autor CLI", "https://github.com/org/repo/commit/");
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM github_deliveries WHERE id=?", Integer.class, delivery)).isEqualTo(1);
    }

    @Test void pushComCloses_deveConcluirTarefaSemUrlPublica() throws Exception {
        byte[] payload = pushPayload("closes #" + taskId);

        send(UUID.randomUUID().toString(), payload, signature(payload));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(tasks.getById(taskId, ownerId).getColumnName()).isEqualTo("Done"));
    }

    @Test void assinaturaInvalida_deveRejeitarEventoMesmoNoModoCli() throws Exception {
        String delivery = UUID.randomUUID().toString();
        byte[] payload = pushPayload("Teste #" + taskId);

        mvc.perform(post("/webhook/github").contentType("application/json").content(payload)
                .header("X-GitHub-Delivery", delivery).header("X-GitHub-Event", "push")
                .header("X-Hub-Signature-256", "sha256=00")).andExpect(status().isUnauthorized());

        assertThat(tasks.getById(taskId, ownerId).getColumnName()).isEqualTo("Backlog");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM github_deliveries WHERE id=?", Integer.class, delivery)).isZero();
    }

    private byte[] pushPayload(String message) throws Exception {
        return json.writeValueAsBytes(Map.of("repository", Map.of("id", repoId),
                "ref", "refs/heads/feature/task-" + taskId + "-teste",
                "commits", List.of(Map.of("id", UUID.randomUUID().toString(), "message", message,
                        "author", Map.of("name", "Autor CLI"), "url", "https://github.com/org/repo/commit/123"))));
    }

    private String signature(byte[] payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("cli-test-secret".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(payload));
    }

    private void send(String delivery, byte[] payload, String signature) throws Exception {
        mvc.perform(post("/webhook/github").contentType("application/json").content(payload)
                .header("X-GitHub-Delivery", delivery).header("X-GitHub-Event", "push")
                .header("X-Hub-Signature-256", signature)).andExpect(status().isAccepted());
    }
}
