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
import java.util.LinkedHashMap;
import java.util.Map;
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

    private Map<String, String> lastStates = Map.of();
    private long lastSentAt;

    @Override
    public void publish(AlarmPanel panel) {

        if (!mqttClient.getState().isConnected()) {
            lastStates = Map.of();
            return;
        }

        Map<String, String> states = new LinkedHashMap<>();
        states.put("guardian/alarm/state", resolveGeneralState(panel));

        if (panel.partitioned()) {
            states.put("guardian/alarm/partitions/a/state", resolvePartitionState(panel.partitionAArmed()));
            states.put("guardian/alarm/partitions/b/state", resolvePartitionState(panel.partitionBArmed()));
        }

        long now = System.nanoTime();
        if (states.equals(lastStates) && now - lastSentAt < TimeUnit.SECONDS.toNanos(5)) {
            return;
        }

        states.forEach(this::publishState);
        lastStates = Map.copyOf(states);
        lastSentAt = now;
    }

    private void publishState(String topic, String state) {

        boolean changed = !state.equals(lastStates.get(topic));

        mqttClient.publishWith()
                .topic(topic)
                .payload(state.getBytes(StandardCharsets.UTF_8))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(false)
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Falha ao publicar estado: {}", topic, error);
                    } else if (changed) {
                        log.info("Estado publicado: {} | {}", topic, state);
                    }
                });
    }

    private String resolvePartitionState(boolean armed) {
        return armed ? "armed_away" : "disarmed";
    }

    private String resolveGeneralState(AlarmPanel panel) {

        if (!panel.partitioned()) {
            return panel.armed() ? "Armado" : "Desarmado";
        }
        if (panel.partitionAArmed() && panel.partitionBArmed()) {
            return "Armado";
        }
        if (panel.partitionAArmed() || panel.partitionBArmed()) {
            return "Parcialmente armado";
        }
        return "Desarmado";
    }
}