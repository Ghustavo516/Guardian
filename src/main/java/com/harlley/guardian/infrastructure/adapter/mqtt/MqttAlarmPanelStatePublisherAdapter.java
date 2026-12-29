package com.harlley.guardian.infrastructure.adapter.mqtt;

import com.harlley.guardian.application.port.out.AlarmPanelStatePublisherPort;
import com.harlley.guardian.domain.model.AlarmPanel;
import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        prefix = "guardian.mqtt",
        name = "enabled",
        havingValue = "true"
)
public class MqttAlarmPanelStatePublisherAdapter implements AlarmPanelStatePublisherPort {

    private static final long REFRESH_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(5);

    private final Mqtt3AsyncClient mqttClient;
    private final MqttControlReadiness readiness;
    private final MqttDiscoveryPublisherAdapter discoveryPublisher;

    private Map<String, String> lastStates = Map.of();
    private Set<Integer> selectedZones = Set.of();
    private Set<Integer> lastBypassedZones = Set.of();

    private long lastSentAt;
    private long lastBypassSyncAt;
    private long lastBypassGeneration = -1;

    private final AtomicBoolean bypassDiscoveryDirty = new AtomicBoolean(true);

    @Override
    public synchronized void publish(AlarmPanel panel) {

        if (!mqttClient.getState().isConnected()) {
            lastStates = Map.of();
            bypassDiscoveryDirty.set(true);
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

        Set<Integer> bypassedZones = resolveBypassedZones(panel);
        long generation = readiness.generation();
        long now = System.nanoTime();

        boolean changed = !bypassedZones.equals(lastBypassedZones);
        boolean newConnection = generation != lastBypassGeneration;
        boolean retryDue = bypassDiscoveryDirty.get() && now - lastBypassSyncAt >= REFRESH_INTERVAL_NANOS;

        boolean synchronizeDiscovery = changed || newConnection || retryDue;

        if (synchronizeDiscovery) {
            bypassDiscoveryDirty.set(false);
            lastBypassSyncAt = now;
            lastBypassGeneration = generation;
            lastBypassedZones = bypassedZones;

            try {
                discoveryPublisher.synchronizeBypassedSensors(
                        bypassedZones,
                        () -> bypassDiscoveryDirty.set(true)
                );

                if (changed || newConnection) {
                    log.info("Sensores anulados sincronizados: {}", bypassedZones);
                }

            } catch (RuntimeException e) {
                bypassDiscoveryDirty.set(true);
                log.error("Falha ao sincronizar o Discovery dos sensores anulados", e);
            }
        }

        // Publica estado somente das zonas selecionadas e efetivamente anuladas.
        for (int zone : bypassedZones) {
            states.put("guardian/alarm/diagnostics/active_bypass_" + zone, "ON");
        }

        if (!synchronizeDiscovery
                && states.equals(lastStates)
                && now - lastSentAt < REFRESH_INTERVAL_NANOS) {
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
                .retain(topic.endsWith("/availability")
                        || topic.startsWith("guardian/alarm/diagnostics/active_bypass_"))
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Falha ao publicar estado: {}", topic, error);
                    } else if (changed) {
                        log.info("Estado publicado: {} | {}", topic, state);
                    }
                });
    }

    @Value("${guardian.mqtt.discovery-zones:26,30}")
    private void configureZones(String configuredZones) {

        if ("all".equalsIgnoreCase(configuredZones.trim())) {
            selectedZones = IntStream.rangeClosed(1, 48)
                    .filter(zone -> zone <= 18 || zone >= 25)
                    .boxed()
                    .collect(Collectors.toUnmodifiableSet());
            return;
        }

        selectedZones = Arrays.stream(configuredZones.split(","))
                .map(String::trim)
                .map(Integer::parseInt)
                .peek(zone -> {
                    if (!((zone >= 1 && zone <= 18) || (zone >= 25 && zone <= 48))) {
                        throw new IllegalArgumentException("Zona inválida: " + zone);
                    }
                })
                .collect(Collectors.toUnmodifiableSet());
    }

    private Set<Integer> resolveBypassedZones(AlarmPanel panel) {
        return panel.zones().stream()
                .filter(zone -> selectedZones.contains(zone.number()))
                .filter(zone -> zone.bypassed())
                .map(zone -> zone.number())
                .collect(Collectors.toUnmodifiableSet());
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
    public synchronized void unavailable() {

        if (mqttClient.getState().isConnected()) {
            publishState("guardian/alarm/availability", "offline");
        }

        lastStates = Map.of("guardian/alarm/availability", "offline");
        bypassDiscoveryDirty.set(true);
    }

    @PreDestroy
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