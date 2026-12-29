package com.harlley.guardian.infrastructure.adapter.mqtt;

import com.harlley.guardian.application.usecase.ControlSilentModeUseCase;
import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3Publish;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        prefix = "guardian.mqtt",
        name = {"enabled", "control-enabled", "silent-mode-enabled"},
        havingValue = "true"
)
public class MqttSilentModeSubscriberAdapter {

    private static final String COMMAND_TOPIC = "guardian/alarm/silent/command";
    private static final String STATE_TOPIC = "guardian/alarm/silent/state";
    private static final String AVAILABILITY_TOPIC = "guardian/alarm/silent/availability";
    private static final long RETRY_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(30);

    private final Mqtt3AsyncClient mqttClient;
    private final ControlSilentModeUseCase useCase;
    private final MqttControlReadiness readiness;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final AtomicBoolean busy = new AtomicBoolean(false);

    private volatile boolean initialized;

    private volatile long subscribedGeneration = -1;
    private volatile long readyGeneration = -1;
    private volatile long retryGeneration = -1;
    private volatile long nextRetryAt;

    @EventListener(ApplicationReadyEvent.class)
    public void subscribe() {
        initialized = true;
        ensureSubscription();
    }

    @Scheduled(fixedDelay = 2000)
    public void ensureSubscription() {
        if (!initialized || !mqttClient.getState().isConnected()) {
            return;
        }

        long generation = readiness.generation();
        if (readyGeneration == generation) {
            return;
        }

        if (retryGeneration == generation && System.nanoTime() - nextRetryAt < 0) {
            return;
        }
        submit(() -> synchronize(generation));
    }

    private void synchronize(long generation) {
        try {
            if (!isCurrentConnection(generation)) {
                return;
            }

            if (subscribedGeneration != generation) {
                publish(AVAILABILITY_TOPIC, "offline");

                var ack = mqttClient.subscribeWith()
                        .topicFilter(COMMAND_TOPIC)
                        .qos(MqttQos.AT_LEAST_ONCE)
                        .callback(message -> receive(message, generation))
                        .send()
                        .get(10, TimeUnit.SECONDS);

                if (ack.getReturnCodes().size() != 1 || ack.getReturnCodes().getFirst().getCode() >= 0x80) {
                    throw new IllegalStateException("Inscrição MQTT do modo silencioso rejeitada");
                }

                if (!isCurrentConnection(generation)) {
                    return;
                }

                subscribedGeneration = generation;

                log.info("Inscrição MQTT do modo silencioso confirmada");
            }

            // Consulta a central após conectar ou reconectar.
            boolean enabled = useCase.isEnabled();
            publishConfirmedState(generation, enabled);

            if (isCurrentConnection(generation)) {
                log.info("Modo silencioso sincronizado: {}", enabled ? "Ativado" : "Desativado");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            handleFailure(generation, e);
        }
    }

    private void receive(Mqtt3Publish message, long generation) {
        if (!isCurrentConnection(generation) || readyGeneration != generation) {
            return;
        }

        if (message.isRetain()) {
            log.warn("Comando retido do modo silencioso ignorado");
            return;
        }

        String command = new String(message.getPayloadAsBytes(), StandardCharsets.UTF_8);
        if (!"ON".equals(command) && !"OFF".equals(command)) {
            log.warn("Comando inválido do modo silencioso");
            return;
        }

        log.info("Comando MQTT do modo silencioso recebido: {}", command);
        if (!submit(() -> execute("ON".equals(command), generation))) {
            log.warn("Já existe uma operação do modo silencioso em execução");
        }
    }

    private void execute(boolean enabled, long generation) {
        try {
            if (!isCurrentConnection(generation) || readyGeneration != generation) {
                return;
            }

            boolean confirmed = useCase.setEnabled(enabled);
            publishConfirmedState(generation, confirmed);

            if (isCurrentConnection(generation)) {
                log.info("Modo silencioso: {}", confirmed ? "Ativado" : "Desativado");
            }

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            handleFailure(generation, e);
        }
    }

    private void publishConfirmedState(long generation, boolean enabled) throws Exception {
        if (!isCurrentConnection(generation)) {
            return;
        }

        publish(STATE_TOPIC, enabled ? "ON" : "OFF");
        if (!isCurrentConnection(generation)) {
            return;
        }

        publish(AVAILABILITY_TOPIC, "online");
        if (isCurrentConnection(generation)) {
            readyGeneration = generation;
        }
    }

    private boolean isCurrentConnection(long generation) {
        return initialized
                && mqttClient.getState().isConnected()
                && readiness.generation() == generation;
    }

    private boolean submit(Runnable task) {

        if (!busy.compareAndSet(false, true)) {
            return false;
        }

        try {
            executor.execute(() -> {
                try {
                    task.run();
                } finally {
                    busy.set(false);
                }
            });
            return true;

        } catch (RuntimeException e) {
            busy.set(false);
            return false;
        }
    }

    private void handleFailure(long generation, Exception error) {
        log.error("Falha na comunicação do modo silencioso", error);

        if (!isCurrentConnection(generation)) {
            return;
        }

        readyGeneration = -1;
        retryGeneration = generation;
        nextRetryAt = System.nanoTime() + RETRY_INTERVAL_NANOS;

        try {
            publish(AVAILABILITY_TOPIC, "offline");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warn("Falha ao publicar indisponibilidade do modo silencioso", e);
        }
    }

    private void publish(String topic, String payload) throws Exception {
        mqttClient.publishWith()
                .topic(topic)
                .payload(payload.getBytes(StandardCharsets.UTF_8))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .send()
                .get(3, TimeUnit.SECONDS);
    }

    @PreDestroy
    public void shutdown() {
        initialized = false;
        readyGeneration = -1;

        executor.shutdownNow();
        if (mqttClient.getState().isConnected()) {
            try {
                publish(AVAILABILITY_TOPIC, "offline");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                log.warn("Falha ao publicar indisponibilidade no encerramento", e);
            }
        }
    }
}