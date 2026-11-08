package com.devboard.service.github;

import com.devboard.entity.Board;
import com.devboard.event.GithubHookCleanupEvent;
import com.devboard.util.CryptoService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GithubHookCleanupServiceTest {
    @Mock JdbcTemplate jdbc;
    @Mock CryptoService crypto;
    @Mock GithubRepositoryClient client;
    @Mock ApplicationEventPublisher events;
    @InjectMocks GithubHookCleanupService service;

    @Test void queue_deveIgnorarHookGerenciadoPeloCli() {
        ReflectionTestUtils.setField(service, "webhookAutoRegister", false);

        service.queue(new Board(), "test-token");

        verifyNoInteractions(jdbc, crypto, client, events);
    }

    @Test void queue_devePreservarLimpezaDeHookAnteriorDaAplicacaoNoModoCli() {
        ReflectionTestUtils.setField(service, "webhookAutoRegister", false);
        Board board = new Board();
        board.setId(2L); board.setGithubRepoId(90L); board.setGithubHookId(123L);
        when(crypto.encrypt("test-token")).thenReturn("encrypted");
        when(jdbc.queryForObject(anyString(), eq(Long.class), eq(2L), eq(90L), eq(123L), eq("encrypted"), eq("PENDING")))
                .thenReturn(5L);

        service.queue(board, "test-token");

        verify(events).publishEvent(new GithubHookCleanupEvent(5L));
        verifyNoInteractions(client);
    }
}
