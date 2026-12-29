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
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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

    private final Mqtt3AsyncClient mqttClient;
    private final ControlSilentModeUseCase useCase;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @EventListener(ApplicationReadyEvent.class)
    public void subscribe() {

        publish(AVAILABILITY_TOPIC, "offline");

        mqttClient.subscribeWith()
                .topicFilter(COMMAND_TOPIC)
                .qos(MqttQos.AT_LEAST_ONCE)
                .callback(this::receive)
                .send()
                .whenComplete((result, error) -> {

                    if (error != null) {
                        log.error(
                                "Falha na inscrição do modo silencioso",
                                error
                        );
                        return;
                    }

                    if (result.getReturnCodes().stream()
                            .anyMatch(code -> code.getCode() >= 0x80)) {
                        log.warn("Inscrição do modo silencioso rejeitada");
                        return;
                    }

                    executor.execute(this::refreshState);
                });
    }

    private void receive(Mqtt3Publish message) {
        if (message.isRetain()) {
            return;
        }

        String command = new String(message.getPayloadAsBytes(), StandardCharsets.UTF_8);

        if (!"ON".equals(command) && !"OFF".equals(command)) {
            return;
        }
        executor.execute(() -> execute("ON".equals(command)));
    }

    private void execute(boolean enabled) {
        try {
            boolean confirmed = useCase.setEnabled(enabled);

            publish(STATE_TOPIC, confirmed ? "ON" : "OFF");
            publish(AVAILABILITY_TOPIC, "online");

            log.info(
                    "Modo silencioso: {}",
                    confirmed ? "Ativado" : "Desativado"
            );

        } catch (Exception e) {
            publish(AVAILABILITY_TOPIC, "offline");
            log.error("Falha ao controlar modo silencioso", e);
        }
    }

    private void refreshState() {
        try {
            boolean enabled = useCase.isEnabled();

            publish(STATE_TOPIC, enabled ? "ON" : "OFF");
            publish(AVAILABILITY_TOPIC, "online");

        } catch (Exception e) {
            publish(AVAILABILITY_TOPIC, "offline");
            log.warn("Modo silencioso indisponível", e);
        }
    }

    private void publish(String topic, String payload) {

        if (!mqttClient.getState().isConnected()) {
            return;
        }

        mqttClient.publishWith()
                .topic(topic)
                .payload(payload.getBytes(StandardCharsets.UTF_8))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Falha ao publicar {}", topic, error);
                    }
                });
    }

    @PreDestroy
    public void shutdown() {
        publish(AVAILABILITY_TOPIC, "offline");
        executor.shutdownNow();
    }
}