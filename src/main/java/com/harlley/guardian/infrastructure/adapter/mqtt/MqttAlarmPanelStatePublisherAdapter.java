package com.harlley.guardian.infrastructure.adapter.mqtt;

import com.harlley.guardian.application.port.out.AlarmPanelStatePublisherPort;
import com.harlley.guardian.domain.model.AlarmPanel;
import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        prefix = "guardian.mqtt",
        name = "enabled",
        havingValue = "true"
)
public class MqttAlarmPanelStatePublisherAdapter implements AlarmPanelStatePublisherPort {

    private final Mqtt3AsyncClient mqttClient;

    private String lastState;
    private long lastSentAt;

    @Override
    public void publish(AlarmPanel panel) {

        if (!mqttClient.getState().isConnected()) {
            lastState = null;
            return;
        }

        String state = panel.armed() ? "Armado" : "Desarmado";

        long now = System.nanoTime();

        if (state.equals(lastState) && now - lastSentAt < TimeUnit.SECONDS.toNanos(5)) {
            return;
        }

        boolean changed = !state.equals(lastState);

        mqttClient.publishWith()
                .topic("guardian/alarm/state")
                .payload(state.getBytes(StandardCharsets.UTF_8))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(false)
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Falha ao publicar estado da central", error);
                    } else if (changed) {
                        log.info("Estado da central publicado: {}", state);
                    }
                });

        lastState = state;
        lastSentAt = now;
    }
}