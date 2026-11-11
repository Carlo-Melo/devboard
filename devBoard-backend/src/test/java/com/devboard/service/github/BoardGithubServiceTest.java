package com.devboard.service.github;
import com.devboard.dto.board.*;
import com.devboard.entity.*;
import com.devboard.entity.enums.ProjectRole;
import com.devboard.event.GithubJobEvent;
import com.devboard.exception.*;
import com.devboard.mapper.GithubMapper;
import com.devboard.repository.*;
import com.devboard.security.PermissionService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BoardGithubServiceTest {
    @Mock BoardRepository boards; @Mock UserRepository users; @Mock TaskRepository tasks;
    @Mock BoardLabelMappingRepository mappings; @Mock PermissionService permissions;
    @Mock GithubRepositoryClient client; @Mock GithubMapper mapper; @Mock ApplicationEventPublisher events;
    @InjectMocks BoardGithubService service;
    Board board; User user; LinkGithubRequest request;
    @BeforeEach void setup() {
        user = new User(); user.setId(1L); user.setGithubLinkVerified(true); user.setGithubToken("fake-test-token");
        lenient().when(users.findLockedById(1L)).thenReturn(Optional.of(user));
        Project p = new Project(); p.setId(10L); p.setOwner(user);
        board = new Board(); board.setId(20L); board.setProject(p);
        request = new LinkGithubRequest(); request.setGithubRepoId(30L);
        lenient().when(boards.findLockedById(20L)).thenReturn(Optional.of(board));
        lenient().when(users.findById(1L)).thenReturn(Optional.of(user));
    }
    @Test void link_devePersistirNoBoardEAgendarWebhook() {
        when(client.repository("fake-test-token",30)).thenReturn(new GithubRepositoryClient.RepositoryData(30,"org","repo","org/repo",null,"https://github.com/org/repo","develop",true,false));
        service.link(20L,request,1L);
        assertThat(board.getGithubRepoId()).isEqualTo(30L); assertThat(board.getDefaultBaseBranch()).isEqualTo("develop");
        assertThat(board.isCreateIssueOnBacklog()).isTrue();
        verify(permissions).requireRole(10L,1L,ProjectRole.ADMIN);
        verify(events).publishEvent(new GithubJobEvent("LINK",20L,30L,1L,null,null,null,1));
    }
    @Test void link_deveRejeitarSegundoRepositorioNoBoard() {
        board.setGithubRepoId(99L);
        assertThatThrownBy(() -> service.link(20L,request,1L)).isInstanceOf(ConflictException.class);
        verifyNoInteractions(client);
    }
    @Test void link_deveRejeitarRepositorioJaVinculadoGlobalmente() {
        when(boards.existsByGithubRepoIdAndArchivedFalse(30L)).thenReturn(true);
        assertThatThrownBy(() -> service.link(20L,request,1L)).isInstanceOf(ConflictException.class);
        verifyNoInteractions(client);
    }
    @Test void link_deveRejeitarRepositorioSemEscrita() {
        when(client.repository("fake-test-token",30)).thenReturn(new GithubRepositoryClient.RepositoryData(30,"org","repo","org/repo",null,"url","main",false,false));
        assertThatThrownBy(() -> service.link(20L,request,1L)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(events);
    }
    @Test void link_deveVerificarPermissaoAntesDeConsultarGithub() {
        doThrow(new AccessDeniedException("denied")).when(permissions).requireRole(10L,1L,ProjectRole.ADMIN);
        assertThatThrownBy(() -> service.link(20L,request,1L)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(client);
    }
    @Test void unlink_devePreservarTarefasELimparTodasReferencias() {
        board.setGithubRepoId(30L); board.setGithubUser(user);
        Task t = new Task(); t.setGithubIssueId(8L); t.setBranch("feature/task-1-demo");
        when(tasks.findByColumnBoardId(20L)).thenReturn(List.of(t));
        service.unlink(20L,1L);
        assertThat(t.getGithubIssueId()).isNull(); assertThat(t.getBranch()).isNull(); assertThat(board.getGithubRepoId()).isNull();
        verify(tasks, never()).delete(any()); verify(mappings).deleteByBoardId(20L);
        verify(events).publishEvent(new GithubJobEvent("REMOVE",20L,30L,1L,null,null,null));
    }
    @Test void sync_deveRejeitarBoardSemRepositorio() {
        assertThatThrownBy(() -> service.sync(20L,1L)).isInstanceOf(InvalidRequestException.class);
    }
    @Test void settings_devePermitirBoardLocal() {
        when(boards.findById(20L)).thenReturn(Optional.of(board));
        service.settings(20L,1L); verify(permissions).requireRole(10L,1L,ProjectRole.VIEWER);
    }
    @Test void update_devePreservarAutomacaoQuandoCampoOmitido() {
        board.setCreateIssueOnBacklog(true);
        service.update(20L, new GithubSettingsRequest(), 1L);
        assertThat(board.isCreateIssueOnBacklog()).isTrue();
        verify(permissions).requireRole(10L, 1L, ProjectRole.ADMIN);
    }
    @Test void update_deveAlterarAutomacaoQuandoCampoInformado() {
        board.setCreateIssueOnBacklog(true);
        GithubSettingsRequest settings = new GithubSettingsRequest();
        settings.setCreateIssueOnBacklog(false);
        service.update(20L, settings, 1L);
        assertThat(board.isCreateIssueOnBacklog()).isFalse();
    }
    @Test void publicRepositories_deveIncluirSomenteRepositorioPublicoDoProprioUsuarioEConsultarVinculoEmLote() {
        var owned = new GithubRepositoryClient.RepositoryData(31,"joao_dev","devBoard","joao_dev/devBoard",null,"url","main",true,false);
        var privateRepo = new GithubRepositoryClient.RepositoryData(32,"joao_dev","secret","joao_dev/secret",null,"url","main",true,true);
        var organization = new GithubRepositoryClient.RepositoryData(33,"senai","devBoard","senai/devBoard",null,"url","main",true,false);
        when(client.authenticatedLogin("fake-test-token")).thenReturn("joao_dev");
        when(client.repositories("fake-test-token")).thenReturn(List.of(owned,privateRepo,organization));
        when(boards.findLinkedGithubRepoIds(List.of(31L))).thenReturn(List.of(31L));
        when(mapper.repository(owned,true)).thenReturn(new GithubRepoResponse(31,"joao_dev/devBoard",null,"url","main",true,false));
        var result=service.publicRepositories(1L,"DEV",0,20);
        assertThat(result.getContent()).containsExactly(new GithubRepoResponse(31,"joao_dev/devBoard",null,"url","main",true,false));
        assertThat(result.getTotalElements()).isEqualTo(1);
        verify(boards).findLinkedGithubRepoIds(List.of(31L));
        verify(boards,never()).existsByGithubRepoId(any());
    }
    @Test void availableRepositories_deveIncluirRepositoriosPrivadosEDeOrganizacoesComEscrita() {
        var owned = new GithubRepositoryClient.RepositoryData(31,"joao_dev","devBoard","joao_dev/devBoard",null,"url","main",true,false);
        var privateRepo = new GithubRepositoryClient.RepositoryData(32,"joao_dev","secret","joao_dev/secret",null,"url","main",true,true);
        var organization = new GithubRepositoryClient.RepositoryData(33,"senai","tcc","senai/tcc",null,"url","main",true,true);
        when(client.repositories("fake-test-token")).thenReturn(List.of(owned,privateRepo,organization));
        when(boards.findLinkedGithubRepoIds(List.of(31L,32L,33L))).thenReturn(List.of(32L));
        when(mapper.repository(owned,false)).thenReturn(new GithubRepoResponse(31,"joao_dev/devBoard",null,"url","main",false,false));
        when(mapper.repository(privateRepo,true)).thenReturn(new GithubRepoResponse(32,"joao_dev/secret",null,"url","main",true,true));
        when(mapper.repository(organization,false)).thenReturn(new GithubRepoResponse(33,"senai/tcc",null,"url","main",false,true));
        var result = service.availableRepositories(1L,"",0,20);
        assertThat(result.getContent()).containsExactly(
                new GithubRepoResponse(31,"joao_dev/devBoard",null,"url","main",false,false),
                new GithubRepoResponse(32,"joao_dev/secret",null,"url","main",true,true),
                new GithubRepoResponse(33,"senai/tcc",null,"url","main",false,true));
        verify(client, never()).authenticatedLogin(anyString());
    }
}
