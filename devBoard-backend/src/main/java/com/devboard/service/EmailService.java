package com.devboard.service;

import com.devboard.entity.User;
import com.devboard.entity.ProjectInvite;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;

    @Value("${app.base-url}")
    private String baseUrl;

    @Value("${app.mail.from}")
    private String from;

    @Async("emailExecutor")
    public void sendVerificationEmail(String email, String code) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(email);
            message.setSubject("Verifique seu email no devBoard");
            message.setText("Seu código de verificação é: " + code + "\nEle expira em 10 minutos.");
            mailSender.send(message);
        } catch (Exception ex) {
            // Não registrar a exceção: provedores de email podem incluir o conteúdo da mensagem.
            log.warn("Não foi possível enviar email de verificação");
        }
    }

    @Async("emailExecutor")
    public void sendPasswordResetEmail(User user, String rawToken, String returnUrl) {
        String link = baseUrl + "/reset-password?token=" + rawToken;
        if (returnUrl != null && returnUrl.startsWith("/") && !returnUrl.startsWith("//") && !returnUrl.contains("\\")
                && returnUrl.chars().noneMatch(Character::isISOControl)) {
            link += "&returnUrl=" + java.net.URLEncoder.encode(returnUrl, java.nio.charset.StandardCharsets.UTF_8);
        }

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(user.getEmail());
            message.setSubject("Recuperação de senha no devBoard");
            message.setText("""
                    Olá, %s!

                    Recebemos uma solicitação para redefinir a senha da sua conta %s no devBoard.
                    Clique no link abaixo para escolher uma nova senha. Este link expira em 24 horas.

                    %s

                    Se você não solicitou isso, apenas ignore este email.
                    """.formatted(user.getFullName() != null ? user.getFullName() : user.getUsername(),
                    user.getAuthProvider() == com.devboard.entity.enums.AuthProvider.GITHUB ? "criada com GitHub" : "criada com email e senha", link));

            mailSender.send(message);
            log.info("Email de recuperação de senha enviado: userId={}", user.getId());
        } catch (Exception ex) {
            log.error("Falha ao enviar email de recuperação de senha: userId={}", user.getId(), ex);
        }
    }

    @Async("emailExecutor")
    public void sendProjectInviteEmail(ProjectInvite invite) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(invite.getEmail());
            message.setSubject("Convite para projeto no devBoard");
            String inviterName = invite.getInvitedBy().getFullName() != null
                    ? invite.getInvitedBy().getFullName() : invite.getInvitedBy().getUsername();
            String link = baseUrl + "/invites/" + invite.getToken();
            message.setText("""
                    Olá!

                    %s convidou você para participar do projeto %s no devBoard como %s.
                    Aceite o convite em até 7 dias pelo link abaixo:

                    %s
                    """.formatted(inviterName, invite.getProject().getName(), invite.getRole(), link));
            mailSender.send(message);
            log.info("Email de convite enviado: inviteId={}", invite.getId());
        } catch (Exception ex) {
            log.error("Falha ao enviar email de convite: inviteId={}", invite.getId(), ex);
        }
    }
}
