package com.devboard.service.github;

import com.devboard.entity.Board;
import com.devboard.entity.Project;
import com.devboard.entity.User;
import com.devboard.event.GithubJobEvent;
import com.devboard.exception.InvalidRequestException;
import com.devboard.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GithubJobServiceTest {
    @Mock BoardRepository boards;
    @Mock TaskRepository tasks;
    @Mock UserRepository users;
    @Mock BoardLabelMappingRepository mappings;
    @Mock GithubRepositoryClient client;
    @Mock GithubEventProcessor processor;
    @Mock GithubLoopService loops;
    @Mock ApplicationEventPublisher events;
    @Mock JdbcTemplate jdbc;
    @InjectMocks GithubJobService service;

    @BeforeEach void setup() {
        ReflectionTestUtils.setField(service, "webhookSecret", "test-secret");
        ReflectionTestUtils.setField(service, "webhookUrl", "http://localhost:8080/webhook/github");
    }

    @Test void link_deveRegistrarHookPorPadrao() {
        Board board = linkedBoard();
        when(client.registerHook(anyString(), eq(90L), anyString(), eq("test-secret"))).thenReturn(123L);

        service.execute(job("LINK", null));

        assertThat(board.getGithubHookId()).isEqualTo(123L);
        assertThat(board.getLastSyncAt()).isNotNull();
    }

    @Test void link_deveSincronizarSemCadastrarHook_noModoCli() {
        Board board = linkedBoard();
        ReflectionTestUtils.setField(service, "webhookAutoRegister", false);

        service.execute(job("LINK", null));

        verify(client, never()).registerHook(anyString(), anyLong(), anyString(), anyString());
        verify(client).issues("test-token", 90L);
        verify(client).branches("test-token", 90L);
        assertThat(board.getGithubHookId()).isNull();
        assertThat(board.getLastSyncAt()).isNotNull();
    }

    @Test void link_deveExigirSegredoTambemNoModoCli() {
        Board board = linkedBoard();
        ReflectionTestUtils.setField(service, "webhookAutoRegister", false);
        ReflectionTestUtils.setField(service, "webhookSecret", "");

        assertThatThrownBy(() -> service.execute(job("LINK", null)))
                .isInstanceOf(InvalidRequestException.class);

        verifyNoInteractions(client);
        assertThat(board.getLastSyncAt()).isNull();
    }

    @Test void link_deveIgnorarGeracaoAntiga_noModoCli() {
        Board board = linkedBoard();
        board.setGithubGeneration(1);
        ReflectionTestUtils.setField(service, "webhookAutoRegister", false);

        service.execute(job("LINK", null));

        verifyNoInteractions(client);
        assertThat(board.getLastSyncAt()).isNull();
    }

    @Test void remove_devePreservarHookDoCliSemConsultarCredencial() {
        ReflectionTestUtils.setField(service, "webhookAutoRegister", false);

        service.execute(job("REMOVE", null));

        verifyNoInteractions(client, users, jdbc, boards);
    }

    @Test void remove_deveLimparHookAnteriorDaAplicacaoMesmoNoModoCli() {
        authenticatedUser();
        ReflectionTestUtils.setField(service, "webhookAutoRegister", false);

        service.execute(job("REMOVE", 123L));

        verify(client).removeHook("test-token", 90L, 123L, "http://localhost:8080/webhook/github");
    }

    @Test void remove_deveManterBuscaPorUrlNoModoPadrao() {
        authenticatedUser();

        service.execute(job("REMOVE", null));

        verify(client).removeHook("test-token", 90L, null, "http://localhost:8080/webhook/github");
    }

    private Board linkedBoard() {
        authenticatedUser();
        Board board = new Board();
        board.setId(2L);
        board.setProject(new Project());
        board.setGithubRepoId(90L);
        when(boards.findLockedById(2L)).thenReturn(Optional.of(board));
        return board;
    }

    private void authenticatedUser() {
        User user = new User();
        user.setGithubLinkVerified(true);
        user.setGithubToken("test-token");
        when(users.findById(7L)).thenReturn(Optional.of(user));
    }

    private GithubJobEvent job(String operation, Long hookId) {
        return new GithubJobEvent(operation, 2L, 90L, 7L, hookId, null, null);
    }
}
