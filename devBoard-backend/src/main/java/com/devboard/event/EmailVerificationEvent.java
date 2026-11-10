package com.devboard.event;

/** O código existe somente na memória durante o envio após o commit. */
public record EmailVerificationEvent(String email, String code) {
    @Override public String toString() { return "EmailVerificationEvent[redacted]"; }
}
