package com.devboard.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ForgotPasswordRequest {

    @NotBlank(message = "Email é obrigatório")
    @Email(message = "Email inválido")
    private String email;

    private String returnUrl;

    /** Sem seleção explícita, a recuperação se aplica à conta de email e senha. */
    private com.devboard.entity.enums.AuthProvider accountType;
}
