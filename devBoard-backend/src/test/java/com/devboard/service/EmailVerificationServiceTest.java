package com.devboard.service;

import com.devboard.entity.User;
import com.devboard.event.EmailVerificationEvent;
import com.devboard.exception.InvalidRequestException;
import com.devboard.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmailVerificationServiceTest {
    @Mock UserRepository repository;
    @Mock ApplicationEventPublisher publisher;
    EmailVerificationService service;
    User user;
    String code;

    @BeforeEach void setUp() {
        service = new EmailVerificationService(repository, new BCryptPasswordEncoder(4), publisher);
        user = new User(); user.setEmail("user@example.com");
        user.setPassword(new BCryptPasswordEncoder(4).encode("Password123"));
        service.issue(user);
        ArgumentCaptor<EmailVerificationEvent> event = ArgumentCaptor.forClass(EmailVerificationEvent.class);
        verify(publisher).publishEvent(event.capture());
        code = event.getValue().code();
        lenient().when(repository.findByEmailForVerification("user@example.com")).thenReturn(Optional.of(user));
    }

    @Test void codigoValidoEhConsumidoUmaUnicaVez() {
        assertThat(user.getVerificationCodeHash()).doesNotContain(code);
        service.verify(user.getEmail(), code, "Password123");
        assertThat(user.isEmailVerified()).isTrue();
        assertThat(user.getVerificationCodeHash()).isNull();
        assertThatThrownBy(() -> service.verify(user.getEmail(), code, "Password123")).isInstanceOf(InvalidRequestException.class);
    }

    @Test void errosInvalidamCodigoNaQuintaTentativa() {
        for (int attempt = 0; attempt < 5; attempt++) {
            assertThatThrownBy(() -> service.verify(user.getEmail(), "not-the-code", "Password123")).isInstanceOf(InvalidRequestException.class);
        }
        assertThat(user.getVerificationAttempts()).isEqualTo(5);
        assertThat(user.getVerificationCodeHash()).isNull();
        assertThatThrownBy(() -> service.verify(user.getEmail(), code, "Password123")).isInstanceOf(InvalidRequestException.class);
    }

    @Test void codigoExpiradoEhInvalidado() {
        user.setVerificationExpiresAt(LocalDateTime.now().minusSeconds(1));
        assertThatThrownBy(() -> service.verify(user.getEmail(), code, "Password123")).isInstanceOf(InvalidRequestException.class);
        assertThat(user.getVerificationCodeHash()).isNull();
    }

    @Test void codigoCorretoNaoAtivaContaSemSenhaCorreta() {
        assertThatThrownBy(() -> service.verify(user.getEmail(), code, "senha-incorreta"))
                .isInstanceOf(InvalidRequestException.class);
        assertThat(user.isEmailVerified()).isFalse();
        assertThat(user.getVerificationAttempts()).isEqualTo(1);
    }

    @Test void reenvioRespeitaIntervaloESubstituiCodigo() {
        String oldHash = user.getVerificationCodeHash();
        service.resend(user.getEmail());
        assertThat(user.getVerificationCodeHash()).isEqualTo(oldHash);
        user.setVerificationSentAt(LocalDateTime.now().minusMinutes(2));
        service.resend(user.getEmail());
        assertThat(user.getVerificationCodeHash()).isNotEqualTo(oldHash);
        verify(publisher, times(2)).publishEvent(any(EmailVerificationEvent.class));
    }
}
