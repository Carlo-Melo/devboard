package com.devboard.controller;

import com.devboard.dto.auth.AuthResponse;
import com.devboard.dto.auth.ChangePasswordRequest;
import com.devboard.dto.auth.LoginRequest;
import com.devboard.dto.auth.RegisterRequest;
import com.devboard.dto.auth.UpdateProfileRequest;
import com.devboard.dto.auth.VerificationEmailRequest;
import com.devboard.dto.auth.VerifyEmailRequest;
import com.devboard.dto.common.MessageResponse;
import com.devboard.dto.common.UserResponse;
import com.devboard.exception.InvalidRequestException;
import com.devboard.ratelimit.RateLimit;
import com.devboard.security.SecurityUser;
import com.devboard.service.AuthService;
import com.devboard.service.EmailVerificationService;
import com.devboard.service.github.GithubOAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.ResponseCookie;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.Map;
import com.devboard.util.HashUtil;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final GithubOAuthService githubOAuthService;
    private final EmailVerificationService emailVerificationService;

    @PostMapping("/register")
    public ResponseEntity<MessageResponse> register(@Valid @RequestBody RegisterRequest request) {
        MessageResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @RateLimit(key = "#httpRequest.remoteAddr", limit = 10, window = 3600)
    @PostMapping("/verification/resend")
    public ResponseEntity<MessageResponse> resendVerification(@Valid @RequestBody VerificationEmailRequest request,
                                                               HttpServletRequest httpRequest) {
        emailVerificationService.resend(request.email());
        return ResponseEntity.ok(new MessageResponse(true, "Se houver uma conta pendente, enviaremos um código."));
    }

    @RateLimit(key = "#httpRequest.remoteAddr", limit = 30, window = 3600)
    @PostMapping("/verification/confirm")
    public ResponseEntity<MessageResponse> verifyEmail(@Valid @RequestBody VerifyEmailRequest request,
                                                       HttpServletRequest httpRequest) {
        emailVerificationService.verify(request.email(), request.code(), request.password());
        return ResponseEntity.ok(new MessageResponse(true, "Email verificado. Você já pode entrar."));
    }

    @RateLimit(key = "#httpRequest.remoteAddr", limit = 10, window = 3600)
    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return ResponseEntity.ok(authService.login(request));
    }

    @GetMapping("/github/login")
    public ResponseEntity<Void> githubLogin(@RequestParam(required = false) String redirectUri, HttpServletRequest request) {
        String browser = HashUtil.generateSecureToken();
        String authorizationUrl = githubOAuthService.buildAuthorizationUrl(redirectUri, browser, null, null);
        return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.SET_COOKIE, browserCookie(browser, request))
                .location(URI.create(authorizationUrl)).build();
    }

    @PostMapping("/github/link/start")
    public ResponseEntity<Map<String, String>> startGithubLink(@AuthenticationPrincipal SecurityUser user, HttpServletRequest request) {
        String browser = HashUtil.generateSecureToken();
        String url = githubOAuthService.buildAuthorizationUrl("/repositories", browser, user.getId(),
                HashUtil.sha256Hex(request.getHeader(HttpHeaders.AUTHORIZATION)));
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, browserCookie(browser, request)).body(Map.of("authorizationUrl", url));
    }

    @PostMapping("/github/link/confirm")
    public ResponseEntity<MessageResponse> confirmGithubLink(@AuthenticationPrincipal SecurityUser user,
            @CookieValue(name = "devboard_oauth", required = false) String browser, HttpServletRequest request) {
        githubOAuthService.confirmLink(user.getId(), browser, HashUtil.sha256Hex(request.getHeader(HttpHeaders.AUTHORIZATION)));
        return ResponseEntity.ok(new MessageResponse(true, "GitHub conectado."));
    }

    @DeleteMapping("/github/link")
    public ResponseEntity<MessageResponse> disconnectGithub(@AuthenticationPrincipal SecurityUser user) {
        githubOAuthService.disconnect(user.getId());
        return ResponseEntity.ok(new MessageResponse(true, "GitHub desconectado."));
    }

    private String browserCookie(String browser, HttpServletRequest request) {
        return ResponseCookie.from("devboard_oauth", browser).httpOnly(true).secure(request.isSecure())
                .sameSite("Lax").path("/api/auth/github").maxAge(600).build().toString();
    }

    @GetMapping("/github/callback")
    public ResponseEntity<Void> githubCallback(@RequestParam(required = false) String code,
                                                @RequestParam(required = false) String state,
                                                @RequestParam(required = false) String error,
                                                @CookieValue(name = "devboard_oauth", required = false) String browser) {
        if (error != null) {
            throw new AccessDeniedException("Autorização do GitHub negada");
        }
        if (code == null || code.isBlank()) {
            throw new InvalidRequestException("Code do GitHub ausente");
        }

        String redirectUrl = githubOAuthService.handleCallback(code, state, browser);
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(redirectUrl)).build();
    }

    @PostMapping("/logout")
    public ResponseEntity<MessageResponse> logout() {
        return ResponseEntity.ok(new MessageResponse(true, "Sessão encerrada"));
    }

    @GetMapping("/me")
    public ResponseEntity<UserResponse> getProfile(@AuthenticationPrincipal SecurityUser user) {
        return ResponseEntity.ok(authService.getProfile(user.getId()));
    }

    @PutMapping("/me")
    public ResponseEntity<UserResponse> updateProfile(@AuthenticationPrincipal SecurityUser user,
                                                       @RequestBody UpdateProfileRequest request) {
        return ResponseEntity.ok(authService.updateProfile(user.getId(), request));
    }

    @PostMapping("/change-password")
    public ResponseEntity<MessageResponse> changePassword(@AuthenticationPrincipal SecurityUser user,
                                                           @Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(user.getId(), request);
        return ResponseEntity.ok(new MessageResponse(true, "Senha alterada com sucesso"));
    }
}
