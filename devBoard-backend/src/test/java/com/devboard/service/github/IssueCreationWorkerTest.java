package com.devboard.service.github;

import com.devboard.async.IssueCreationWorker;
import com.devboard.event.IssueCreationEvent;
import com.devboard.exception.ExternalServiceException;
import com.devboard.exception.GithubAuthenticationException;
import com.devboard.repository.GithubIssueCreationRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;

/** Tests the worker with a simulated GitHub client. */
class IssueCreationWorkerTest {
    IssueCreationService service = mock(IssueCreationService.class);
    GithubIssueCreationRepository operations = mock(GithubIssueCreationRepository.class);
    GithubRepositoryClient client = mock(GithubRepositoryClient.class);
    IssueCreationWorker worker = new IssueCreationWorker(service, operations, client);
    IssueCreationService.Request request = new IssueCreationService.Request(5L, 90L, "token", "Título", "corpo");

    @Test void sucesso_confirmaUmaUnicaCriacao() throws Exception {
        var response = new ObjectMapper().readTree("{\"id\":20,\"number\":7,\"html_url\":\"https://github.com/o/r/issues/7\"}");
        when(service.claim(5L)).thenReturn(request); when(client.createIssue("token", 90L, "Título", "corpo")).thenReturn(response);
        worker.onScheduled(new IssueCreationEvent(5L));
        verify(client, times(1)).createIssue("token", 90L, "Título", "corpo"); verify(service).complete(5L, response);
    }
    @Test void timeout_marcaConciliacaoSemReenviar() {
        when(service.claim(5L)).thenReturn(request); when(client.createIssue("token", 90L, "Título", "corpo")).thenThrow(new ExternalServiceException("timeout"));
        worker.onScheduled(new IssueCreationEvent(5L));
        verify(client, times(1)).createIssue("token", 90L, "Título", "corpo"); verify(service).uncertain(5L); verify(service, never()).failed(5L);
    }
    @Test void recusaDefinitiva_permiteRecuperacaoSegura() {
        when(service.claim(5L)).thenReturn(request); when(client.createIssue("token", 90L, "Título", "corpo")).thenThrow(new GithubAuthenticationException("expirado"));
        worker.onScheduled(new IssueCreationEvent(5L));
        verify(service).authenticationFailed(5L); verify(service, never()).uncertain(5L);
    }
    @Test void falhaAoSalvarARespostaExigeConciliacao() throws Exception {
        var response = new ObjectMapper().readTree("{\"id\":20,\"number\":7}");
        when(service.claim(5L)).thenReturn(request); when(client.createIssue("token", 90L, "Título", "corpo")).thenReturn(response);
        doThrow(new com.devboard.exception.ConflictException("falha local")).when(service).complete(5L, response);
        worker.onScheduled(new IssueCreationEvent(5L));
        verify(service).uncertain(5L); verify(service, never()).failed(5L);
        verify(client, times(1)).createIssue("token", 90L, "Título", "corpo");
    }
}
