package com.devboard.security;

import com.devboard.exception.InvalidRequestException;
import com.devboard.service.EmailService;
import com.devboard.service.EmailVerificationService;
import com.devboard.service.github.GithubClient;
import com.devboard.repository.UserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.UriComponentsBuilder;
import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import org.mockito.ArgumentCaptor;

/** Usa exclusivamente o banco isolado fornecido pela variável de teste. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "SEC01_TEST_DB_URL", matches = ".+")
class EmailVerificationPostgresIntegrationTest {
    private static final String SECRET = "test-only-secret-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("SEC01_TEST_DB_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("SEC01_TEST_DB_USER"));
        registry.add("spring.datasource.password", () -> "");
        registry.add("app.jwt.secret", () -> SECRET);
        registry.add("app.encryption.key", () -> "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired EmailVerificationService service;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired JwtTokenProvider jwt;
    @MockBean EmailService emailService;
    @MockBean GithubClient githubClient;
    String email;
    long id;

    @BeforeEach void setup() {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        email = suffix + "@example.com";
        id = jdbc.queryForObject("INSERT INTO users (username,email,password,verification_code_hash,verification_expires_at,verification_sent_at) VALUES (?,?,?,?,now()+interval '10 minutes',now()) RETURNING id",
                Long.class, "u" + suffix, email, encoder.encode("Password123"), encoder.encode("12345678"));
    }

    @Test void tentativasEConsumoPersistemEmTransacaoSeparada() {
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> service.verify(email, "00000000", "Password123")).isInstanceOf(InvalidRequestException.class);
        }
        assertThat(jdbc.queryForObject("select verification_attempts from users where id=?", Integer.class, id)).isEqualTo(5);
        assertThat(jdbc.queryForObject("select verification_code_hash from users where id=?", String.class, id)).isNull();
        assertThatThrownBy(() -> service.verify(email, "12345678", "Password123")).isInstanceOf(InvalidRequestException.class);
    }

    @Test void expiracaoEhPersistidaMesmoComErro() {
        jdbc.update("update users set verification_expires_at=now()-interval '1 minute' where id=?", id);
        assertThatThrownBy(() -> service.verify(email, "12345678", "Password123")).isInstanceOf(InvalidRequestException.class);
        assertThat(jdbc.queryForObject("select verification_code_hash from users where id=?", String.class, id)).isNull();
    }

    @Test void codigoValidoConsomeEJwtAntigoContinuaRecusado() throws Exception {
        String oldToken = Jwts.builder().subject("old").claim("userId", id).claim("email", email)
                .issuedAt(new Date()).expiration(new Date(System.currentTimeMillis() + 60000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + oldToken)).andExpect(status().isUnauthorized());
        service.verify(email.toUpperCase(java.util.Locale.ROOT), "12345678", "Password123");
        assertThat(jdbc.queryForObject("select email_verified from users where id=?", Boolean.class, id)).isTrue();
        assertThat(jdbc.queryForObject("select verification_code_hash from users where id=?", String.class, id)).isNull();
        assertThatThrownBy(() -> service.verify(email, "12345678", "Password123")).isInstanceOf(InvalidRequestException.class);
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + oldToken)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("emailOrUsername", email.toUpperCase(java.util.Locale.ROOT), "password", "Password123"))))
                .andExpect(status().isOk());
    }

    @Test void cadastroPendenteSoEntraDepoisDoCodigoEnviadoAposCommit() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String newEmail = suffix + "@example.com";
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
                Map.of("username", "u" + suffix, "email", newEmail, "password", "Password123", "confirmPassword", "Password123"))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.token").doesNotExist());
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(emailService, timeout(2000)).sendVerificationEmail(eq(newEmail), code.capture());
        String login = json.writeValueAsString(Map.of("emailOrUsername", newEmail, "password", "Password123"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(login)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/verification/confirm").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", newEmail, "code", code.getValue(), "password", "Password123"))))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(login))
                .andExpect(status().isOk()).andExpect(jsonPath("$.token").isString());
    }

    @Test void vinculoOAuthExigeMesmoNavegadorEMesmoJwt() throws Exception {
        jdbc.update("update users set email_verified=true where id=?", id);
        String token = "Bearer " + jwt.generateToken(users.findById(id).orElseThrow());
        MvcResult start = mvc.perform(post("/api/auth/github/link/start").header("Authorization", token))
                .andExpect(status().isOk()).andReturn();
        Cookie cookie = start.getResponse().getCookie("devboard_oauth");
        assertThat(cookie).isNotNull();
        String url = json.readTree(start.getResponse().getContentAsString()).get("authorizationUrl").asText();
        String state = UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst("state");
        long githubId = 900000000L + id;
        when(githubClient.exchangeCode(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new GithubClient.TokenResponse("fake-token"));
        when(githubClient.fetchProfile("fake-token"))
                .thenReturn(new GithubClient.GithubProfile(githubId, "octocat", "Octo", null));
        when(githubClient.fetchPrimaryVerifiedEmail("fake-token")).thenReturn(email);
        mvc.perform(get("/api/auth/github/callback").param("state", state).param("code", "code")
                .cookie(new Cookie("devboard_oauth", "different-browser"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/auth/github/callback").param("state", state).param("code", "code").cookie(cookie))
                .andExpect(status().isFound());
        mvc.perform(post("/api/auth/github/link/confirm").cookie(cookie)).andExpect(status().isUnauthorized());
        String otherSession = Jwts.builder().subject("other-session").claim("userId", id).claim("email", email)
                .claim("securityVersion", 1).issuedAt(new Date()).expiration(new Date(System.currentTimeMillis() + 60000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
        mvc.perform(post("/api/auth/github/link/confirm").cookie(cookie).header("Authorization", "Bearer " + otherSession))
                .andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("select github_id from users where id=?", Long.class, id)).isNull();
        mvc.perform(post("/api/auth/github/link/confirm").cookie(cookie).header("Authorization", token)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select github_link_verified from users where id=?", Boolean.class, id)).isTrue();
    }

    @Test void loginGithubComMesmoEmailCriaContaSeparadaESemAcessoAosProjetosLocais() throws Exception {
        jdbc.update("update users set email_verified=true where id=?", id);
        String localToken = jwt.generateToken(users.findById(id).orElseThrow());
        MvcResult created = mvc.perform(post("/api/projects").header("Authorization", "Bearer " + localToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Projeto privado da conta local\"}"))
                .andExpect(status().isCreated()).andReturn();
        long projectId = json.readTree(created.getResponse().getContentAsString()).get("id").asLong();
        long githubId = 800000000L + id;
        when(githubClient.exchangeCode(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new GithubClient.TokenResponse("fake-separate-token"));
        when(githubClient.fetchProfile("fake-separate-token"))
                .thenReturn(new GithubClient.GithubProfile(githubId, "gh" + id, "Github", null));
        when(githubClient.fetchPrimaryVerifiedEmail("fake-separate-token")).thenReturn(email);
        MvcResult start = mvc.perform(get("/api/auth/github/login")).andExpect(status().isFound()).andReturn();
        Cookie cookie = start.getResponse().getCookie("devboard_oauth");
        String state = UriComponentsBuilder.fromUriString(start.getResponse().getHeader("Location"))
                .build().getQueryParams().getFirst("state");
        MvcResult callback = mvc.perform(get("/api/auth/github/callback").param("state", state)
                        .param("code", "fake-code").cookie(cookie)).andExpect(status().isFound()).andReturn();
        String fragment = java.net.URI.create(callback.getResponse().getHeader("Location")).getFragment();
        String githubToken = java.util.Arrays.stream(fragment.split("&"))
                .filter(part -> part.startsWith("token=")).findFirst().orElseThrow().substring(6);
        Long githubUserId = jwt.getUserId(jwt.parseClaims(githubToken).orElseThrow());
        assertThat(githubUserId).isNotEqualTo(id);
        assertThat(jdbc.queryForObject("select count(*) from users where lower(btrim(email))=lower(btrim(?))", Integer.class, email)).isEqualTo(2);
        mvc.perform(get("/api/projects/" + projectId).header("Authorization", "Bearer " + githubToken))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("emailOrUsername", email, "password", "Password123"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.id").value(id));
        assertThat(jdbc.queryForObject("select github_id from users where id=?", Long.class, id)).isNull();
    }

    @Test void contaGithubHistoricaEhRestauradaPeloMesmoIdSemVincularContaLocal() throws Exception {
        long githubId = 850000000L + id;
        long historicalId = jdbc.queryForObject("insert into users(username,email,auth_provider,github_historical_id) values(?,?, 'GITHUB', ?) returning id",
                Long.class, "oldgh" + id, email, githubId);
        when(githubClient.exchangeCode(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new GithubClient.TokenResponse("fake-historical-token"));
        when(githubClient.fetchProfile("fake-historical-token"))
                .thenReturn(new GithubClient.GithubProfile(githubId, "oldgh" + id, "Github", null));
        when(githubClient.fetchPrimaryVerifiedEmail("fake-historical-token")).thenReturn(email);
        MvcResult start = mvc.perform(get("/api/auth/github/login")).andExpect(status().isFound()).andReturn();
        String state = UriComponentsBuilder.fromUriString(start.getResponse().getHeader("Location"))
                .build().getQueryParams().getFirst("state");
        mvc.perform(get("/api/auth/github/callback").param("state", state).param("code", "code")
                        .cookie(start.getResponse().getCookie("devboard_oauth"))).andExpect(status().isFound());
        assertThat(jdbc.queryForObject("select github_id from users where id=?", Long.class, historicalId)).isEqualTo(githubId);
        assertThat(jdbc.queryForObject("select github_id from users where id=?", Long.class, id)).isNull();
    }

    @Test void recuperacaoSelecionaOrigemMesmoQuandoAsContasUsamOMesmoEmail() throws Exception {
        long githubUserId = jdbc.queryForObject("insert into users(username,email,auth_provider,email_verified) values(?,?, 'GITHUB', true) returning id",
                Long.class, "ghreset" + id, email);
        mvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "accountType", "GITHUB"))))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from password_reset_tokens where user_id=?", Integer.class, githubUserId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from password_reset_tokens where user_id=?", Integer.class, id)).isZero();
        mvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email))))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from password_reset_tokens where user_id=?", Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from password_reset_tokens where user_id=? and status='PENDING'", Integer.class, githubUserId)).isEqualTo(1);
    }

    @Test void cadastroLocalTambemPodeSerCriadoDepoisDaContaGithubComMesmoEmail() throws Exception {
        String address = "githubfirst" + id + "@example.com";
        long githubUserId = jdbc.queryForObject("insert into users(username,email,auth_provider,email_verified,github_id,github_link_verified) values(?,?, 'GITHUB', true, ?, true) returning id",
                Long.class, "githubfirst" + id, address, 910000000L + id);
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", "localafter" + id, "email", address,
                                "password", "Password123", "confirmPassword", "Password123"))))
                .andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("select count(*) from users where lower(btrim(email))=lower(btrim(?))", Integer.class, address)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select github_id from users where id=?", Long.class, githubUserId)).isEqualTo(910000000L + id);
        assertThat(jdbc.queryForObject("select github_id from users where username=?", Long.class, "localafter" + id)).isNull();
    }

    @Test void cadastrosConcorrentesComEmailEquivalenteRetornamRespostaGenericaEGravamUmaConta() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String address = suffix + "@example.com";
        CountDownLatch start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> {
                start.await();
                return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
                        Map.of("username", "a" + suffix, "email", address, "password", "Password123", "confirmPassword", "Password123")))).andReturn().getResponse().getStatus();
            });
            var second = executor.submit(() -> {
                start.await();
                return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
                        Map.of("username", "b" + suffix, "email", address.toUpperCase(java.util.Locale.ROOT), "password", "Password123", "confirmPassword", "Password123")))).andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(first.get(20, TimeUnit.SECONDS)).isEqualTo(201);
            assertThat(second.get(20, TimeUnit.SECONDS)).isEqualTo(201);
            assertThat(jdbc.queryForObject("select count(*) from users where lower(btrim(email))=lower(btrim(?))", Integer.class, address)).isEqualTo(1);
        } finally { executor.shutdownNow(); }
    }
}
