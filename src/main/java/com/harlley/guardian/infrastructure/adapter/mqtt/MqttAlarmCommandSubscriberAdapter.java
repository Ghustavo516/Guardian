package com.harlley.guardian.infrastructure.adapter.mqtt;

import com.harlley.guardian.application.usecase.ControlAlarmUseCase;
import com.harlley.guardian.domain.enums.AlarmPartition;
import com.hivemq.client.mqtt.MqttGlobalPublishFilter;
import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3Publish;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Component
@ConditionalOnProperty(
        prefix = "guardian.mqtt",
        name = {"enabled", "control-enabled"},
        havingValue = "true"
)
public class MqttAlarmCommandSubscriberAdapter {

    private static final String TOPIC_PARTITION_A = "guardian/alarm/partitions/a/command";
    private static final String TOPIC_PARTITION_B = "guardian/alarm/partitions/b/command";
    private static final String TOPIC_GENERAL = "guardian/alarm/command";

    private static final int MAX_PAYLOAD_SIZE = 1024;
    private static final long COMMAND_MAX_AGE_MS = 10000;
    private static final long COMMAND_CLOCK_TOLERANCE_MS = 2000;

    private final Mqtt3AsyncClient mqttClient;
    private final ObjectMapper objectMapper;
    private final ControlAlarmUseCase controlAlarmUseCase;
    private final MqttControlReadiness readiness;

    private final ExecutorService executor;
    private final AtomicBoolean subscribing = new AtomicBoolean(false);
    private final AtomicBoolean busy = new AtomicBoolean(false);

    private volatile boolean initialized;
    private long lastAcceptedAt;

    @Autowired
    public MqttAlarmCommandSubscriberAdapter(Mqtt3AsyncClient mqttClient,
                                             ObjectMapper objectMapper,
                                             ControlAlarmUseCase controlAlarmUseCase,
                                             MqttControlReadiness readiness) {
        this(mqttClient, objectMapper, controlAlarmUseCase, readiness, Executors.newSingleThreadExecutor());
    }

    MqttAlarmCommandSubscriberAdapter(Mqtt3AsyncClient mqttClient,
                                      ObjectMapper objectMapper,
                                      ControlAlarmUseCase controlAlarmUseCase,
                                      MqttControlReadiness readiness,
                                      ExecutorService executor) {
        this.mqttClient = mqttClient;
        this.objectMapper = objectMapper;
        this.controlAlarmUseCase = controlAlarmUseCase;
        this.readiness = readiness;
        this.executor = executor;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void subscribe() {
        mqttClient.publishes(MqttGlobalPublishFilter.SUBSCRIBED, this::receive);
        initialized = true;
        ensureSubscriptions();
    }

    @Scheduled(fixedDelay = 5000)
    public void ensureSubscriptions() {

        if (!initialized
                || !mqttClient.getState().isConnected()
                || readiness.isReady()) {
            return;
        }

        if (!subscribing.compareAndSet(false, true)) {
            return;
        }

        long generation = readiness.generation();

        try {
            CompletableFuture.allOf(
                            subscribeTopic(TOPIC_PARTITION_A),
                            subscribeTopic(TOPIC_PARTITION_B),
                            subscribeTopic(TOPIC_GENERAL)
                    ).orTimeout(10, TimeUnit.SECONDS)
                    .whenComplete((result, error) -> {
                        try {
                            if (error != null) {
                                log.error("Falha nas inscrições de controle MQTT", error);
                                return;
                            }

                            if (initialized && mqttClient.getState().isConnected()) {
                                readiness.markReady(generation);

                                if (readiness.isReady()) {
                                    log.info("Inscrições de controle MQTT confirmadas");
                                }
                            }
                        } finally {
                            subscribing.set(false);
                        }
                    });
        } catch (RuntimeException e) {
            subscribing.set(false);
            log.error("Falha ao solicitar inscrições MQTT", e);
        }
    }

    private CompletableFuture<Void> subscribeTopic(String topic) {
        return mqttClient.subscribeWith()
                .topicFilter(topic)
                .qos(MqttQos.AT_LEAST_ONCE)
                .send()
                .thenAccept(ack -> {
                    if (ack.getReturnCodes().size() != 1
                            || ack.getReturnCodes().getFirst().getCode() >= 0x80) {

                        throw new IllegalStateException("Inscrição MQTT rejeitada: " + topic);
                    }
                    log.debug("Inscrição MQTT confirmada: {}", topic);
                });
    }

    void receive(Mqtt3Publish message) {

        if (!initialized || !readiness.isReady()) {
            return;
        }
        if (message.isRetain()) {
            log.warn("Comando MQTT retido ignorado");
            return;
        }

        byte[] payload = message.getPayloadAsBytes();

        if (payload.length == 0 || payload.length > MAX_PAYLOAD_SIZE) {
            log.warn("Tamanho inválido do payload MQTT");
            return;
        }

        try {
            JsonNode json = objectMapper.readTree(payload);
            String action = json.path("action").asText();

            if (!json.path("issued_at").isIntegralNumber()) {
                log.warn("Comando MQTT sem horário válido");
                return;
            }

            long issuedAt = json.path("issued_at").asLong();
            if (!action.equals("ARM_AWAY") && !action.equals("DISARM")) {
                log.warn("Comando MQTT não suportado");
                return;
            }

            if (!isValidCommandTime(issuedAt)) {
                log.warn("Comando MQTT expirado ou inválido");
                return;
            }

            AlarmPartition partition = resolvePartition(message.getTopic().toString());
            submitCommand(action, partition, issuedAt);
        } catch (RuntimeException e) {
            log.warn("Falha ao processar comando MQTT");
        }
    }

    private void submitCommand(String action, AlarmPartition partition, long issuedAt) {
        if (!busy.compareAndSet(false, true)) {
            log.warn("Já existe um comando em execução");
            return;
        }

        try {
            if (!initialized || !readiness.isReady()) {
                busy.set(false);
                return;
            }
            if (issuedAt <= lastAcceptedAt) {
                busy.set(false);
                log.warn("Comando MQTT duplicado ignorado");
                return;
            }

            lastAcceptedAt = issuedAt;
            long generation = readiness.generation();
            executor.execute(() -> execute(action, partition, issuedAt, generation));
        } catch (RuntimeException e) {
            busy.set(false);
            log.error("Falha ao encaminhar comando MQTT para execução");
        }
    }

    private boolean isValidCommandTime(long issuedAt) {
        long now = System.currentTimeMillis();
        return issuedAt >= now - COMMAND_MAX_AGE_MS && issuedAt <= now + COMMAND_CLOCK_TOLERANCE_MS;
    }

    private AlarmPartition resolvePartition(String topic) {
        return switch (topic) {
            case TOPIC_PARTITION_A -> AlarmPartition.A;
            case TOPIC_PARTITION_B -> AlarmPartition.B;
            case TOPIC_GENERAL -> AlarmPartition.ALL;
            default -> throw new IllegalArgumentException("Tópico de controle inválido");
        };
    }

    private void execute(String action, AlarmPartition partition, long issuedAt, long generation) {
        try {
            if (!initialized
                    || !readiness.isReady()
                    || readiness.generation() != generation
                    || !mqttClient.getState().isConnected()) {

                log.warn("Comando cancelado antes da execução: comunicação indisponível");
                return;
            }

            if (!isValidCommandTime(issuedAt)) {
                log.warn("Comando expirado antes da execução");
                return;
            }
            log.info("Executando comando {} | Partição: {}", action, partition);

            if ("ARM_AWAY".equals(action)) {
                controlAlarmUseCase.arm(partition);
            } else {
                controlAlarmUseCase.disarm(partition);
            }
            log.info("Comando confirmado | Ação: {} | Partição: {}", action, partition);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Execução do comando interrompida");
        } catch (Exception e) {
            log.error("Não foi possível confirmar o comando da partição {}", partition, e);
        } finally {
            busy.set(false);
        }
    }

    @PreDestroy
    public void shutdown() {
        initialized = false;
        readiness.markOffline();
        executor.shutdownNow();
    }
}