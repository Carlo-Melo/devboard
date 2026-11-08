package com.devboard.service;

import com.devboard.entity.User;
import com.devboard.event.EmailVerificationEvent;
import com.devboard.exception.InvalidRequestException;
import com.devboard.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class EmailVerificationService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_ATTEMPTS = 5;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;

    /** Called in the transaction that creates the user. */
    public void issue(User user) {
        String code = String.format("%08d", RANDOM.nextInt(100_000_000));
        user.setVerificationCodeHash(passwordEncoder.encode(code));
        user.setVerificationExpiresAt(LocalDateTime.now().plusMinutes(10));
        user.setVerificationSentAt(LocalDateTime.now());
        user.setVerificationAttempts(0);
        eventPublisher.publishEvent(new EmailVerificationEvent(user.getEmail(), code));
    }

    @Transactional
    public void resend(String email) {
        userRepository.findByEmailForVerification(email).ifPresent(user -> {
            if (!user.isEmailVerified() && (user.getVerificationSentAt() == null
                    || user.getVerificationSentAt().isBefore(LocalDateTime.now().minusMinutes(1)))) {
                issue(user);
            }
        });
    }

    @Transactional(noRollbackFor = InvalidRequestException.class)
    public void verify(String email, String code, String password) {
        User user = userRepository.findByEmailForVerification(email).orElse(null);
        if (user == null || user.isEmailVerified() || user.getVerificationCodeHash() == null) {
            throw invalidCode();
        }
        if (user.getVerificationExpiresAt() == null || !user.getVerificationExpiresAt().isAfter(LocalDateTime.now())) {
            user.setVerificationCodeHash(null);
            throw invalidCode();
        }
        if (user.getPassword() == null || !passwordEncoder.matches(password, user.getPassword())
                || !passwordEncoder.matches(code, user.getVerificationCodeHash())) {
            user.setVerificationAttempts(user.getVerificationAttempts() + 1);
            if (user.getVerificationAttempts() >= MAX_ATTEMPTS) {
                user.setVerificationCodeHash(null);
            }
            throw invalidCode();
        }
        user.setVerificationCodeHash(null);
        user.setVerificationExpiresAt(null);
        user.setEmailVerified(true);
    }

    private InvalidRequestException invalidCode() {
        return new InvalidRequestException("Código inválido, expirado ou esgotado. Solicite outro código.");
    }
}
