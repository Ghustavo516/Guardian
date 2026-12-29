package com.harlley.guardian.infrastructure.adapter.security;

import com.harlley.guardian.application.port.out.AdminPinVerifierPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class AdminPinVerifierAdapter implements AdminPinVerifierPort {

    private static final int MAX_ATTEMPTS = 5;
    private static final long LOCK_DURATION = TimeUnit.MINUTES.toNanos(5);

    private final String configuredPin;

    private int failedAttempts;
    private boolean locked;
    private long lockedAt;

    public AdminPinVerifierAdapter(@Value("${guardian.admin.pin:}") String configuredPin) {
        this.configuredPin = configuredPin;
    }

    @Override
    public synchronized boolean verify(String pin) {

        if (!configuredPin.matches("[0-9]{6,12}")) {
            log.warn("PIN administrativo não configurado corretamente");
            return false;
        }

        long now = System.nanoTime();

        if (locked) {
            if (now - lockedAt < LOCK_DURATION) {
                return false;
            }

            locked = false;
            failedAttempts = 0;
        }

        boolean valid = pin != null
                && pin.matches("[0-9]{6,12}")
                && MessageDigest.isEqual(
                configuredPin.getBytes(StandardCharsets.UTF_8),
                pin.getBytes(StandardCharsets.UTF_8)
        );

        if (valid) {
            failedAttempts = 0;
            return true;
        }

        failedAttempts++;

        if (failedAttempts >= MAX_ATTEMPTS) {
            locked = true;
            lockedAt = now;
            log.warn("Operações administrativas temporariamente bloqueadas");
        }
        return false;
    }
}