package org.example.be.auth.event;

/** Published when a session starts (closes an open inactive-account cleanup case, among others). */
public record UserSignedInEvent(Long userId) {
}
