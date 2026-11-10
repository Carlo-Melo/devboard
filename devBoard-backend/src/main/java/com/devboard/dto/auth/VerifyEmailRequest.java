package com.devboard.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VerifyEmailRequest(@NotBlank @Email String email,
                                 @NotBlank @Pattern(regexp = "[0-9]{8}") String code,
                                 @NotBlank String password) {}
