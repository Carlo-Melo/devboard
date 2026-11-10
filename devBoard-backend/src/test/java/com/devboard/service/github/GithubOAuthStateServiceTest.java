package com.devboard.service.github;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class GithubOAuthStateServiceTest {
    @Test void statePertenceAoNavegadorEUsaUmaVez() {
        GithubOAuthStateService service = new GithubOAuthStateService();
        String state = service.create("/projects", "navegador-a", null, null);
        assertThat(service.consume(state, "navegador-b")).isEmpty();
        assertThat(service.consume(state, "navegador-a")).isPresent();
        assertThat(service.consume(state, "navegador-a")).isEmpty();
    }
}
