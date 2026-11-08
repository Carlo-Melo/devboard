package com.devboard.async;

import com.devboard.event.GithubHookCleanupEvent;
import com.devboard.service.github.GithubHookCleanupService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class GithubHookCleanupListener {
    private final GithubHookCleanupService cleanup;
    @Async("githubExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCleanup(GithubHookCleanupEvent event) {
        try { cleanup.process(event.id()); }
        catch (Exception ignored) { /* A rotina agendada retomará o registro pendente. */ }
    }
}
