package com.harlley.guardian.infrastructure.adapter.mqtt;

import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

@Component
public class MqttControlReadiness {

    private final AtomicLong generation = new AtomicLong();

    private volatile long readyGeneration = -1;

    public long generation() {
        return generation.get();
    }

    public boolean isReady() {
        return readyGeneration == generation.get();
    }

    public void markReady(long currentGeneration) {
        if (currentGeneration == generation.get()) {
            readyGeneration = currentGeneration;
        }
    }

    public void markOffline() {
        generation.incrementAndGet();
    }
}