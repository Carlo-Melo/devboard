package com.devboard.service.github;

import com.devboard.dto.auth.AuthResponse;
import com.devboard.entity.User;
import com.devboard.entity.Board;
import com.devboard.entity.enums.AuthProvider;
import com.devboard.exception.ExternalServiceException;
import com.devboard.exception.InvalidRequestException;
import com.devboard.exception.ConflictException;
import com.devboard.repository.UserRepository;
import com.devboard.repository.BoardRepository;
import com.devboard.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GithubOAuthServiceTest {

    private static final String CODE = "code-fake";
    private static final String STATE = "state-fake";

    @Mock
    private UserRepository userRepository;

    @Mock
    private BoardRepository boardRepository;

    @Mock
    private GithubHookCleanupService hookCleanup;

    @Mock
    private AuthService authService;

    @Mock
    private GithubClient githubClient;

    @Mock
    private GithubOAuthStateService stateService;

    @InjectMocks
    private GithubOAuthService githubOAuthService;

    private GithubClient.GithubProfile profile;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(githubOAuthService, "clientId", "client-id-fake");
        ReflectionTestUtils.setField(githubOAuthService, "clientSecret", "client-secret-fake");
        ReflectionTestUtils.setField(githubOAuthService, "callbackUrl", "http://localhost:8080/api/auth/github/callback");
        ReflectionTestUtils.setField(githubOAuthService, "frontendBaseUrl", "http://localhost:4200");

        profile = new GithubClient.GithubProfile(999L, "octocat", "Octo Cat", "http://avatar.example.com/octocat.png");

        lenient().when(stateService.consume(STATE, "browser-fake")).thenReturn(Optional.of(new GithubOAuthStateService.Flow("hash", "/boards/1", null, null)));
        lenient().when(githubClient.exchangeCode(CODE, "client-id-fake", "client-secret-fake",
                        "http://localhost:8080/api/auth/github/callback"))
                .thenReturn(new GithubClient.TokenResponse("access-token-fake"));
        lenient().when(githubClient.fetchProfile("access-token-fake")).thenReturn(profile);
        lenient().when(githubClient.fetchPrimaryVerifiedEmail("access-token-fake")).thenReturn("octocat@example.com");
        lenient().when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(authService.buildAuthResponse(any(User.class))).thenReturn(
                AuthResponse.builder().token("jwt-fake").expiresAt(LocalDateTime.now().plusHours(24)).build());
    }

    @Test
    void handleCallback_deveCriarNovoUsuario_quandoNaoEncontradoPorGithubIdNemEmail() {
        when(userRepository.findLockedByGithubId(999L)).thenReturn(Optional.empty());
        when(userRepository.existsByUsername("octocat")).thenReturn(false);

        String redirectUrl = githubOAuthService.handleCallback(CODE, STATE, "browser-fake");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());

        User saved = captor.getValue();
        assertThat(saved.getUsername()).isEqualTo("octocat");
        assertThat(saved.getEmail()).isEqualTo("octocat@example.com");
        assertThat(saved.getAuthProvider()).isEqualTo(AuthProvider.GITHUB);
        assertThat(saved.getPassword()).isNull();
        assertThat(saved.getGithubId()).isEqualTo(999L);
        assertThat(saved.getGithubToken()).isEqualTo("access-token-fake");
        assertThat(redirectUrl).startsWith("http://localhost:4200/auth/github/callback#token=jwt-fake");
        assertThat(redirectUrl).contains("returnUrl=%2Fboards%2F1");
    }

    @Test
    void handleCallback_deveGerarSufixoNumerico_quandoUsernameColide() {
        when(userRepository.findLockedByGithubId(999L)).thenReturn(Optional.empty());
        when(userRepository.existsByUsername("octocat")).thenReturn(true);
        when(userRepository.existsByUsername("octocat2")).thenReturn(false);

        githubOAuthService.handleCallback(CODE, STATE, "browser-fake");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getUsername()).isEqualTo("octocat2");
    }

    @Test
    void handleCallback_deveManterUsernameComNoMaximo39Caracteres_quandoColide() {
        String githubUsername = "a".repeat(39);
        profile = new GithubClient.GithubProfile(999L, githubUsername, "Octo Cat", "http://avatar.example.com/octocat.png");
        when(githubClient.fetchProfile("access-token-fake")).thenReturn(profile);

        when(userRepository.findLockedByGithubId(999L)).thenReturn(Optional.empty());
        when(userRepository.existsByUsername(githubUsername)).thenReturn(true);
        when(userRepository.existsByUsername("a".repeat(38) + "2")).thenReturn(false);

        githubOAuthService.handleCallback(CODE, STATE, "browser-fake");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getUsername()).isEqualTo("a".repeat(38) + "2");
    }

    @Test
    void buildAuthorizationUrl_deveCodificarParametrosOAuth_eManterValores() {
        when(stateService.create(null, "browser-fake", null, null)).thenReturn("state-fake");

        String authorizationUrl = githubOAuthService.buildAuthorizationUrl(null, "browser-fake", null, null);
        URI uri = URI.create(authorizationUrl);
        String decodedQuery = URLDecoder.decode(uri.getRawQuery(), StandardCharsets.UTF_8);

        assertThat(uri.getScheme()).isEqualTo("https");
        assertThat(uri.getHost()).isEqualTo("github.com");
        assertThat(uri.getPath()).isEqualTo("/login/oauth/authorize");
        assertThat(authorizationUrl).doesNotContain(" ");
        assertThat(decodedQuery).contains("client_id=client-id-fake");
        assertThat(decodedQuery).contains("redirect_uri=http://localhost:8080/api/auth/github/callback");
        assertThat(decodedQuery).contains("scope=repo user:email");
        assertThat(decodedQuery).contains("state=state-fake");
    }

    @Test
    void handleCallback_deveAtualizarUsuarioExistente_quandoEncontradoPorGithubId() {
        User existing = new User();
        existing.setId(5L);
        existing.setUsername("octocat");
        existing.setEmail("octocat@example.com");
        existing.setAuthProvider(AuthProvider.GITHUB);
        existing.setGithubId(999L);
        existing.setEmailVerified(true);
        existing.setGithubLinkVerified(true);

        when(userRepository.findLockedByGithubId(999L)).thenReturn(Optional.of(existing));

        githubOAuthService.handleCallback(CODE, STATE, "browser-fake");

        verify(userRepository, never()).existsByEmailIgnoreCase(any());
        assertThat(existing.getGithubToken()).isEqualTo("access-token-fake");
        assertThat(existing.getGithubUsername()).isEqualTo("octocat");
    }

    @Test
    void handleCallback_deveCriarContaGithubSeparadaMesmoComEmailIgual() {
        User traditional = new User();
        traditional.setId(7L);
        traditional.setUsername("joao_dev");
        traditional.setEmail("octocat@example.com");
        traditional.setPassword("hash-fake");
        traditional.setAuthProvider(AuthProvider.TRADITIONAL);

        when(userRepository.findLockedByGithubId(999L)).thenReturn(Optional.empty());
        when(userRepository.existsByUsername("octocat")).thenReturn(false);

        assertThat(githubOAuthService.handleCallback(CODE, STATE, "browser-fake"))
                .contains("#token=jwt-fake");

        assertThat(traditional.getAuthProvider()).isEqualTo(AuthProvider.TRADITIONAL);
        assertThat(traditional.getPassword()).isEqualTo("hash-fake");
        assertThat(traditional.getGithubId()).isNull();
        assertThat(traditional.getGithubToken()).isNull();
        ArgumentCaptor<User> created = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(created.capture());
        assertThat(created.getValue().getAuthProvider()).isEqualTo(AuthProvider.GITHUB);
        assertThat(created.getValue().getEmail()).isEqualTo(traditional.getEmail());
        assertThat(created.getValue()).isNotSameAs(traditional);
    }

    @Test
    void handleCallback_deveLancarInvalidRequest_quandoStateInvalido() {
        when(stateService.consume(STATE, "browser-fake")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> githubOAuthService.handleCallback(CODE, STATE, "browser-fake"))
                .isInstanceOf(InvalidRequestException.class);

        verify(githubClient, never()).exchangeCode(any(), any(), any(), any());
    }

    @Test
    void vinculoExigeConfirmacaoDaMesmaSessaoENavegador() {
        when(stateService.consume(STATE, "browser-fake"))
                .thenReturn(Optional.of(new GithubOAuthStateService.Flow("hash", "/repositories", 7L, "session-a")));
        User user = new User(); user.setId(7L); user.setEmailVerified(true);
        when(userRepository.findLockedById(7L)).thenReturn(Optional.of(user));
        when(userRepository.findByGithubId(999L)).thenReturn(Optional.empty());

        assertThat(githubOAuthService.handleCallback(CODE, STATE, "browser-fake")).contains("#link=confirm");
        assertThat(user.getGithubId()).isNull();
        assertThatThrownBy(() -> githubOAuthService.confirmLink(7L, "outro-browser", "session-a"))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> githubOAuthService.confirmLink(7L, "browser-fake", "session-b"))
                .isInstanceOf(InvalidRequestException.class);
        githubOAuthService.confirmLink(7L, "browser-fake", "session-a");
        assertThat(user.getGithubId()).isEqualTo(999L);
        assertThat(user.isGithubLinkVerified()).isTrue();
        assertThat(user.getGithubToken()).isEqualTo("access-token-fake");
        assertThatThrownBy(() -> githubOAuthService.confirmLink(7L, "browser-fake", "session-a"))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void vinculoRejeitaGithubIdAssociadoAOutraConta() {
        when(stateService.consume(STATE, "browser-fake"))
                .thenReturn(Optional.of(new GithubOAuthStateService.Flow("hash", "/repositories", 7L, "session-a")));
        User user = new User(); user.setId(7L);
        User other = new User(); other.setId(8L);
        when(userRepository.findLockedById(7L)).thenReturn(Optional.of(user));
        when(userRepository.findByGithubId(999L)).thenReturn(Optional.of(other));
        githubOAuthService.handleCallback(CODE, STATE, "browser-fake");
        assertThatThrownBy(() -> githubOAuthService.confirmLink(7L, "browser-fake", "session-a"))
                .isInstanceOf(ConflictException.class);
        assertThat(user.getGithubId()).isNull();
    }

    @Test
    void loginRecusaVinculoHistoricoNaoRevalidado() {
        User historical = new User(); historical.setId(7L); historical.setGithubId(999L); historical.setEmailVerified(true);
        when(userRepository.findLockedByGithubId(999L)).thenReturn(Optional.of(historical));
        assertThatThrownBy(() -> githubOAuthService.handleCallback(CODE, STATE, "browser-fake"))
                .isInstanceOf(ConflictException.class);
        verify(authService, never()).buildAuthResponse(any());
    }

    @Test
    void desconectarSuspendeBoardsAntesDeLimparCredencial() {
        User user = new User(); user.setId(7L); user.setPassword("hash");
        user.setGithubLinkVerified(true); user.setGithubId(999L); user.setGithubToken("token");
        Board board = new Board(); board.setId(10L); board.setGithubRepoId(42L); board.setGithubHookId(50L);
        when(userRepository.findLockedById(7L)).thenReturn(Optional.of(user));
        when(boardRepository.findLockedByGithubUserId(7L)).thenReturn(java.util.List.of(board));
        githubOAuthService.disconnect(7L);
        verify(hookCleanup).queue(board, "token");
        assertThat(board.isGithubReauthRequired()).isTrue();
        assertThat(board.getGithubGeneration()).isEqualTo(1);
        assertThat(board.getGithubRepoId()).isEqualTo(42L);
        assertThat(user.getGithubId()).isNull();
        assertThat(user.getGithubToken()).isNull();
    }

    @Test
    void handleCallback_devePropagarExcecao_quandoGithubIndisponivel() {
        when(githubClient.exchangeCode(eq(CODE), any(), any(), any()))
                .thenThrow(new ExternalServiceException("GitHub indisponível"));

        assertThatThrownBy(() -> githubOAuthService.handleCallback(CODE, STATE, "browser-fake"))
                .isInstanceOf(ExternalServiceException.class);

        verify(userRepository, never()).save(any());
    }
}
