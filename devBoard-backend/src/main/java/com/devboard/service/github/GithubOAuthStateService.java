package com.devboard.service.github;

import com.devboard.util.HashUtil;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Proteção CSRF do handshake OAuth do GitHub: o {@code state} é opaco, de uso único e
 * carrega o {@code redirectUri} original do frontend. Guardado em memória (Caffeine),
 * suficiente para o MVP — mesmo padrão de {@code ratelimit.RateLimiterService}.
 */
@Component
public class GithubOAuthStateService {

    public record Flow(String browserHash, String returnUrl, Long userId, String sessionHash) {}

    private final Cache<String, Flow> states = Caffeine.newBuilder()
            .maximumSize(10000)
            .expireAfterWrite(10, TimeUnit.MINUTES)
            .build();

    public String create(String redirectUri, String browser, Long userId, String sessionHash) {
        String state = HashUtil.generateSecureToken();
        String safeReturn = redirectUri != null && redirectUri.startsWith("/") && !redirectUri.startsWith("//")
                && !redirectUri.contains("\\") && redirectUri.chars().noneMatch(Character::isISOControl) ? redirectUri : "/projects";
        states.put(state, new Flow(HashUtil.sha256Hex(browser), safeReturn, userId, sessionHash));
        return state;
    }

    /** Remove o state (uso único) e devolve o redirectUri associado, se o state for válido. */
    public Optional<Flow> consume(String state, String browser) {
        if (state == null || browser == null) {
            return Optional.empty();
        }

        Flow flow = states.getIfPresent(state);
        if (flow == null || !flow.browserHash().equals(HashUtil.sha256Hex(browser))) {
            return Optional.empty();
        }

        return states.asMap().remove(state, flow) ? Optional.of(flow) : Optional.empty();
    }
}
