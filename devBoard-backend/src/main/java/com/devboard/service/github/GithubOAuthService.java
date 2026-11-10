package com.devboard.service.github;

import com.devboard.dto.auth.AuthResponse;
import com.devboard.entity.User;
import com.devboard.entity.enums.AuthProvider;
import com.devboard.exception.InvalidRequestException;
import com.devboard.exception.ConflictException;
import com.devboard.repository.UserRepository;
import com.devboard.repository.BoardRepository;
import com.devboard.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import com.devboard.util.HashUtil;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

/**
 * Orquestra o login via GitHub OAuth (spec-authentication.md §4.3/§4.4): inicia o handshake,
 * troca o code por token, resolve/cria o usuário e emite o JWT do devBoard.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GithubOAuthService {

    private static final String OAUTH_SCOPES = "repo user:email";
    private static final String DEFAULT_RETURN_URL = "/projects";
    private static final int GITHUB_USERNAME_MAX_LENGTH = 39;

    private final UserRepository userRepository;
    private final AuthService authService;
    private final GithubClient githubClient;
    private final GithubOAuthStateService stateService;
    private final BoardRepository boardRepository;
    private final GithubHookCleanupService hookCleanup;
    private final Cache<String, PendingLink> pendingLinks = Caffeine.newBuilder()
            .maximumSize(10000).expireAfterWrite(10, TimeUnit.MINUTES).build();

    private record PendingLink(Long userId, String sessionHash, GithubClient.GithubProfile profile, String token) {
        @Override public String toString() { return "PendingLink[redacted]"; }
    }

    @Value("${app.github.client-id}")
    private String clientId;

    @Value("${app.github.client-secret}")
    private String clientSecret;

    @Value("${app.github.callback-url}")
    private String callbackUrl;

    @Value("${app.base-url}")
    private String frontendBaseUrl;

    public String buildAuthorizationUrl(String redirectUri, String browser, Long userId, String sessionHash) {
        String state = stateService.create(redirectUri, browser, userId, sessionHash);

        return UriComponentsBuilder.fromUriString("https://github.com/login/oauth/authorize")
                .queryParam("client_id", clientId)
                .queryParam("redirect_uri", callbackUrl)
                .queryParam("scope", OAUTH_SCOPES)
                .queryParam("state", state)
                .build()
                .encode()
                .toUriString();
    }

    @Transactional
    public String handleCallback(String code, String state, String browser) {
        GithubOAuthStateService.Flow flow = stateService.consume(state, browser)
                .orElseThrow(() -> new InvalidRequestException("State do GitHub inválido ou expirado"));

        GithubClient.TokenResponse tokenResponse = githubClient.exchangeCode(code, clientId, clientSecret, callbackUrl);
        GithubClient.GithubProfile profile = githubClient.fetchProfile(tokenResponse.accessToken());
        String email = githubClient.fetchPrimaryVerifiedEmail(tokenResponse.accessToken());

        if (flow.userId() != null) {
            pendingLinks.put(HashUtil.sha256Hex(browser), new PendingLink(flow.userId(), flow.sessionHash(), profile, tokenResponse.accessToken()));
            return frontendBaseUrl + "/auth/github/callback#link=confirm";
        }

        User user = resolveUser(profile, email, tokenResponse.accessToken());
        AuthResponse authResponse = authService.buildAuthResponse(user);

        log.info("Login via GitHub bem-sucedido: userId={}, githubId={}", user.getId(), profile.id());
        return buildFrontendRedirectUrl(authResponse, flow.returnUrl());
    }

    @Transactional
    public void confirmLink(Long userId, String browser, String sessionHash) {
        if (browser == null) throw new InvalidRequestException("Vínculo inválido ou expirado");
        String key = HashUtil.sha256Hex(browser);
        PendingLink pending = pendingLinks.getIfPresent(key);
        if (pending == null || !pending.userId().equals(userId) || !pending.sessionHash().equals(sessionHash)
                || !pendingLinks.asMap().remove(key, pending)) {
            throw new InvalidRequestException("Vínculo inválido ou expirado");
        }
        User user = userRepository.findLockedById(userId).orElseThrow(() -> new InvalidRequestException("Conta indisponível"));
        userRepository.findByGithubId(pending.profile().id()).ifPresent(existing -> {
            if (!existing.getId().equals(userId)) throw new ConflictException("Identidade GitHub já vinculada.");
        });
        if (user.getGithubId() != null && !user.getGithubId().equals(pending.profile().id())) {
            throw new ConflictException("Desconecte a identidade GitHub anterior antes de conectar outra.");
        }
        user.setGithubId(pending.profile().id());
        user.setGithubUsername(pending.profile().login());
        user.setGithubToken(pending.token());
        user.setGithubLinkVerified(true);
    }

    @Transactional
    public void disconnect(Long userId) {
        User user = userRepository.findLockedById(userId).orElseThrow(() -> new InvalidRequestException("Conta indisponível"));
        if (user.getPassword() == null) throw new InvalidRequestException("Defina uma senha antes de desconectar o GitHub.");
        String token = user.getGithubToken();
        for (var board : boardRepository.findLockedByGithubUserId(userId)) {
            hookCleanup.queue(board, token);
            board.setGithubReauthRequired(true);
            board.setGithubGeneration(board.getGithubGeneration() + 1);
            board.setGithubHookId(null);
        }
        user.setGithubLinkVerified(false);
        user.setGithubId(null);
        user.setGithubUsername(null);
        user.setGithubToken(null);
    }

    private User resolveUser(GithubClient.GithubProfile profile, String email, String accessToken) {
        User linked = userRepository.findLockedByGithubId(profile.id()).orElse(null);
        User user;
        if (linked != null) {
            user = linked;
        } else {
            user = userRepository.findHistoricalGithubAccount(profile.id()).orElse(null);
            if (user == null) {
                user = createUser(profile, email);
            } else {
                // O GitHub autenticou o mesmo ID que criou esta conta; nunca restaura
                // automaticamente vínculos históricos em contas TRADITIONAL.
                user.setEmail(email);
                user.setEmailVerified(true);
                user.setGithubLinkVerified(true);
                user.setGithubHistoricalId(null);
            }
        }

        if (user.getId() != null && (!user.isGithubLinkVerified() || !user.isEmailVerified())) {
            throw new ConflictException("Não foi possível concluir o login pelo GitHub.");
        }

        user.setGithubId(profile.id());
        user.setGithubUsername(profile.login());
        user.setGithubToken(accessToken);
        if (user.getAvatarUrl() == null) {
            user.setAvatarUrl(profile.avatarUrl());
        }

        return userRepository.save(user);
    }

    private User createUser(GithubClient.GithubProfile profile, String email) {
        User user = new User();
        user.setUsername(resolveAvailableUsername(profile.login()));
        user.setEmail(email);
        user.setFullName(profile.name());
        user.setAvatarUrl(profile.avatarUrl());
        user.setAuthProvider(AuthProvider.GITHUB);
        user.setPassword(null);
        user.setEmailVerified(true);
        user.setGithubLinkVerified(true);

        log.info("Nova conta criada via login GitHub: githubId={}", profile.id());
        return user;
    }

    private String resolveAvailableUsername(String githubLogin) {
        String candidate = githubLogin;
        int suffix = 2;
        while (userRepository.existsByUsername(candidate)) {
            candidate = withNumericSuffix(githubLogin, suffix++);
        }
        return candidate;
    }

    /** Mantém o username derivado do GitHub dentro do limite de 39 caracteres em caso de colisão. */
    private String withNumericSuffix(String githubLogin, int suffix) {
        String suffixValue = String.valueOf(suffix);
        int maxBaseLength = GITHUB_USERNAME_MAX_LENGTH - suffixValue.length();
        String base = githubLogin.substring(0, Math.min(githubLogin.length(), maxBaseLength));

        while (base.endsWith("-")) {
            base = base.substring(0, base.length() - 1);
        }

        return base + suffixValue;
    }

    private String buildFrontendRedirectUrl(AuthResponse authResponse, String redirectUri) {
        String returnUrl = (redirectUri == null || redirectUri.isBlank()) ? DEFAULT_RETURN_URL : redirectUri;

        String fragment = "token=" + authResponse.getToken()
                + "&expiresAt=" + authResponse.getExpiresAt()
                + "&returnUrl=" + URLEncoder.encode(returnUrl, StandardCharsets.UTF_8);

        return frontendBaseUrl + "/auth/github/callback#" + fragment;
    }
}
