package com.devboard.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record VerificationEmailRequest(@NotBlank @Email String email) {}
