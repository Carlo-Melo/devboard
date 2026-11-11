package com.devboard.service.github;

import com.devboard.entity.*;
import com.devboard.entity.enums.*;
import com.devboard.event.IssueCreationEvent;
import com.devboard.exception.ConflictException;
import com.devboard.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import java.time.LocalDateTime;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IssueCreationServiceTest {
    @Mock GithubIssueCreationRepository operations;
    @Mock BoardRepository boards;
    @Mock TaskRepository tasks;
    @Mock ApplicationEventPublisher events;
    @InjectMocks IssueCreationService service;
    Board board; Task task; GithubIssueCreation operation;
    @BeforeEach void setup() {
        Project project = new Project(); project.setId(1L);
        board = new Board(); board.setId(2L); board.setProject(project); board.setGithubRepoId(90L); board.setGithubGeneration(3);
        User user = new User(); user.setId(7L); user.setGithubLinkVerified(true); user.setGithubToken("test-token"); board.setGithubUser(user);
        BoardColumn column = new BoardColumn(); column.setBoard(board); column.setRole(ColumnRole.BACKLOG);
        task = new Task(); task.setId(42L); task.setColumn(column); task.setTitle("Título original"); task.setDescription("Descrição original");
        operation = new GithubIssueCreation(); operation.setId(5L); operation.setTask(task); operation.setBoardId(2L);
        operation.setRepositoryId(90L); operation.setGeneration(3); operation.setActorId(7L);
        operation.setMarker("a459b82d-2ad4-42f2-8ff8-ab9242489867"); operation.setTitle(task.getTitle());
        operation.setDescription(task.getDescription()); operation.setStatus(IssueCreationStatus.PENDING); operation.setUpdatedAt(LocalDateTime.now());
    }
    @Test void schedule_persisteRetratoEPublicaEvento() {
        when(operations.findByTaskId(42L)).thenReturn(Optional.empty());
        when(operations.saveAndFlush(any())).thenAnswer(call -> { GithubIssueCreation op = call.getArgument(0); op.setId(5L); return op; });
        service.schedule(task, 7L);
        ArgumentCaptor<GithubIssueCreation> saved = ArgumentCaptor.forClass(GithubIssueCreation.class);
        verify(operations).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(IssueCreationStatus.PENDING);
        assertThat(saved.getValue().getTitle()).isEqualTo("Título original");
        assertThat(saved.getValue().getMarker()).matches("[0-9a-f-]{36}");
        verify(events).publishEvent(new IssueCreationEvent(5L));
    }
    @Test void claim_usaCredencialDoBoardERetrato() {
        when(operations.findBoardId(5L)).thenReturn(Optional.of(2L)); when(operations.findLocked(5L)).thenReturn(Optional.of(operation));
        when(boards.findLockedById(2L)).thenReturn(Optional.of(board)); when(tasks.findLockedById(42L)).thenReturn(Optional.of(task));
        task.setTitle("Título editado");
        var request = service.claim(5L);
        assertThat(request.title()).isEqualTo("Título original"); assertThat(request.token()).isEqualTo("test-token");
        assertThat(request.body()).contains("Descrição original", operation.getMarker());
        assertThat(request.toString()).doesNotContain("test-token", "Descrição original");
        assertThat(operation.getStatus()).isEqualTo(IssueCreationStatus.IN_PROGRESS);
    }
    @Test void claim_cancelaGeracaoSubstituida() {
        when(operations.findBoardId(5L)).thenReturn(Optional.of(2L)); when(operations.findLocked(5L)).thenReturn(Optional.of(operation));
        when(boards.findLockedById(2L)).thenReturn(Optional.of(board)); when(tasks.findLockedById(42L)).thenReturn(Optional.of(task));
        board.setGithubGeneration(4);
        assertThat(service.claim(5L)).isNull(); assertThat(operation.getStatus()).isEqualTo(IssueCreationStatus.CANCELLED);
    }
    @Test void pendenteOuIncerta_bloqueiaVinculoManual() {
        operation.setStatus(IssueCreationStatus.RECONCILIATION_REQUIRED);
        when(operations.findByTaskId(42L)).thenReturn(Optional.of(operation));
        assertThatThrownBy(() -> service.requireNoActiveOperation(task)).isInstanceOf(ConflictException.class);
    }
    @Test void markerDesconhecido_naoAssociaTarefa() throws Exception {
        var issue = new ObjectMapper().readTree("{\"body\":\"<!-- devboard-issue:a459b82d-2ad4-42f2-8ff8-ab9242489867 -->\"}");
        when(operations.findIdByMarkerAndBoardIdAndRepositoryIdAndGeneration(anyString(), eq(2L), eq(90L), eq(3L))).thenReturn(Optional.empty());
        assertThat(service.reconcile(board, issue)).isFalse(); verifyNoInteractions(tasks);
    }
    @Test void limiteDeTaxaAgendaEsperaEEncerraNaTerceiraTentativa() {
        operation.setStatus(IssueCreationStatus.IN_PROGRESS); operation.setAttempts(1);
        when(operations.findLocked(5L)).thenReturn(Optional.of(operation));
        service.rateLimited(5L, 90);
        assertThat(operation.getStatus()).isEqualTo(IssueCreationStatus.PENDING);
        assertThat(operation.getNextAttemptAt()).isAfter(LocalDateTime.now().plusSeconds(80));
        operation.setStatus(IssueCreationStatus.IN_PROGRESS); operation.setAttempts(3);
        service.rateLimited(5L, 90);
        assertThat(operation.getStatus()).isEqualTo(IssueCreationStatus.FAILED);
    }
    @Test void removeSomenteMarcadorConhecidoDaDescricaoVisivel() {
        when(operations.findIdByMarkerAndBoardIdAndRepositoryIdAndGeneration(operation.getMarker(), 2L, 90L, 3L)).thenReturn(Optional.of(5L));
        String body = "Descrição\n\n<!-- devboard-issue:" + operation.getMarker() + " -->";
        assertThat(service.visibleBody(board, body)).isEqualTo("Descrição");
    }
    @Test void trocaDeVinculoDuranteChamadaPreservaResultadoParaInvestigacao() throws Exception {
        operation.setStatus(IssueCreationStatus.IN_PROGRESS); board.setGithubGeneration(4);
        when(operations.findBoardId(5L)).thenReturn(Optional.of(2L));
        when(boards.findLockedById(2L)).thenReturn(Optional.of(board));
        when(operations.findLocked(5L)).thenReturn(Optional.of(operation));
        var response = new ObjectMapper().readTree("{\"id\":123,\"number\":9,\"html_url\":\"https://github.com/org/repo/issues/9\"}");
        service.complete(5L, response);
        assertThat(operation.getStatus()).isEqualTo(IssueCreationStatus.RECONCILIATION_REQUIRED);
        assertThat(operation.getRemoteIssueId()).isEqualTo(123L);
        assertThat(operation.getRemoteIssueNumber()).isEqualTo(9);
        assertThat(task.getGithubIssueId()).isNull();
        verifyNoInteractions(tasks);
    }
}
