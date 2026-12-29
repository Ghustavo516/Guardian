package com.harlley.guardian.infrastructure.adapter.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AdminPinVerifierAdapterTest {

    private AdminPinVerifierAdapter verifier;

    @BeforeEach
    void setUp() {
        verifier = new AdminPinVerifierAdapter("123456");
    }

    @Test
    void shouldAcceptCorrectPin() {
        assertTrue(verifier.verify("123456"));
    }

    @Test
    void shouldRejectIncorrectPin() {
        assertFalse(verifier.verify("654321"));
    }

    @Test
    void shouldRejectNullPin() {
        assertFalse(verifier.verify(null));
    }

    @Test
    void shouldRejectNonNumericPin() {
        assertFalse(verifier.verify("abcdef"));
    }

    @Test
    void shouldRejectUnconfiguredPin() {
        var unconfigured = new AdminPinVerifierAdapter("");
        assertFalse(unconfigured.verify("123456"));
    }

    @Test
    void shouldRejectInvalidConfiguredPin() {
        var invalid = new AdminPinVerifierAdapter("123");

        assertFalse(invalid.verify("123"));
    }

    @Test
    void shouldLockAfterFiveFailedAttempts() {
        for (int i = 0; i < 5; i++) {
            assertFalse(verifier.verify("999999"));
        }
        assertFalse(verifier.verify("123456"));
    }

    @Test
    void shouldResetFailedAttemptsAfterSuccessfulVerification() {
        for (int i = 0; i < 4; i++) {
            assertFalse(verifier.verify("999999"));
        }
        assertTrue(verifier.verify("123456"));

        for (int i = 0; i < 4; i++) {
            assertFalse(verifier.verify("999999"));
        }
        assertTrue(verifier.verify("123456"));
    }
}