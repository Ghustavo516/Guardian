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
    private final MqttControlReadiness readiness;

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
        states.put("guardian/alarm/control/state", resolveGeneralControlState(panel));
        states.put("guardian/alarm/control/availability", readiness.isReady() ? "online" : "offline");
        states.put("guardian/alarm/availability", "online");
        states.put("guardian/alarm/diagnostics/siren", resolveBinaryState(panel.sirenActive()));
        states.put("guardian/alarm/diagnostics/power_failure", resolveBinaryState(panel.powerFailure()));
        states.put("guardian/alarm/diagnostics/battery_low", resolveBinaryState(panel.batteryLow()));
        states.put("guardian/alarm/diagnostics/communication_failure", resolveBinaryState(panel.communicationFailure()));

        if (panel.partitioned()) {
            states.put("guardian/alarm/partitions/a/state", resolvePartitionState(panel.partitionAArmed()));
            states.put("guardian/alarm/partitions/b/state", resolvePartitionState(panel.partitionBArmed()));
        }

        for (var zone : panel.zones()) {
            states.put("guardian/alarm/diagnostics/zone_%d_bypassed".formatted(zone.number()),
                    resolveBinaryState(zone.bypassed()));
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
                .retain(topic.endsWith("/availability"))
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

    private String resolveGeneralControlState(AlarmPanel panel) {

        if (!panel.partitioned()) {
            return resolvePartitionState(panel.armed());
        }
        if (panel.partitionAArmed() && panel.partitionBArmed()) {
            return "armed_away";
        }
        if (!panel.partitionAArmed() && !panel.partitionBArmed()) {
            return "disarmed";
        }
        return "None";
    }

    @Override
    public void unavailable() {
        if (mqttClient.getState().isConnected()) {
            publishState("guardian/alarm/availability", "offline");
        }
        lastStates = Map.of("guardian/alarm/availability", "offline");
    }

    @jakarta.annotation.PreDestroy
    public void shutdown() {
        if (!mqttClient.getState().isConnected()) {
            return;
        }

        try {
            mqttClient.publishWith()
                    .topic("guardian/alarm/availability")
                    .payload("offline".getBytes(StandardCharsets.UTF_8))
                    .qos(MqttQos.AT_LEAST_ONCE)
                    .retain(true)
                    .send()
                    .get(2, TimeUnit.SECONDS);

        } catch (Exception e) {
            log.warn("Não foi possível publicar indisponibilidade no encerramento");
        }
    }

    private String resolveBinaryState(boolean active) {
        return active ? "ON" : "OFF";
    }
}