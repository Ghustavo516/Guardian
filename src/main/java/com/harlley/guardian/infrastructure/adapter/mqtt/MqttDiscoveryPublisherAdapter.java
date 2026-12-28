package com.harlley.guardian.infrastructure.adapter.mqtt;

import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        prefix = "guardian.mqtt",
        name = "enabled",
        havingValue = "true"
)
public class MqttDiscoveryPublisherAdapter {

    private final Mqtt3AsyncClient mqttClient;
    private final ObjectMapper objectMapper;

    @Value("${guardian.mqtt.discovery-zones:26,30}")
    private String configuredZones;

    @EventListener(ApplicationReadyEvent.class)
    public void publishDiscovery() {

        if (!mqttClient.getState().isConnected()) {
            log.warn("MQTT indisponível para Discovery");
            return;
        }

        log.info("Iniciando MQTT Discovery");

        for (String zone : configuredZones.split(",")) {
            publishZoneDiscovery(Integer.parseInt(zone.trim()));
        }
        publishAlarmStateDiscovery();
        publishPartitionDiscovery("A");
        publishPartitionDiscovery("B");
    }

    private void publishZoneDiscovery(int zone) {

        String topic = "homeassistant/event/guardian/zone_%d/config".formatted(zone);

        Map<String, Object> payload = Map.of(
                "name", "Zona " + zone,
                "unique_id", "guardian_zone_" + zone,
                "state_topic", "guardian/alarm/zones/%d/event".formatted(zone),
                "event_types", List.of(
                        "zone_opened",
                        "zone_closed",
                        "zone_violated",
                        "zone_violation_cleared",
                        "zone_bypassed",
                        "zone_bypass_cleared"
                ),
                "icon", "mdi:door",
                "qos", 1,
                "device", createDevice()
        );

        mqttClient.publishWith()
                .topic(topic)
                .payload(objectMapper.writeValueAsBytes(payload))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Falha ao publicar Discovery da zona {}", zone, error);
                    } else {
                        log.info("Discovery publicado para zona {}", zone);
                    }
                });
    }

    private void publishAlarmStateDiscovery() {

        String topic = "homeassistant/sensor/guardian/alarm_state/config";

        Map<String, Object> payload = Map.of(
                "name", "Estado do alarme",
                "unique_id", "guardian_alarm_state",
                "state_topic", "guardian/alarm/state",
                "icon", "mdi:shield-home",
                "expire_after", 15,
                "qos", 1,
                "device", createDevice()
        );

        mqttClient.publishWith()
                .topic(topic)
                .payload(objectMapper.writeValueAsBytes(payload))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Falha no Discovery do estado do alarme", error);
                    } else {
                        log.info("Discovery do estado do alarme publicado");
                    }
                });
    }

    private void publishPartitionDiscovery(String partition) {

        String id = partition.toLowerCase(java.util.Locale.ROOT);

        String topic = "homeassistant/sensor/guardian/partition_%s/config".formatted(id);

        Map<String, Object> payload = Map.of(
                "name", "Partição " + partition,
                "unique_id", "guardian_partition_" + id,
                "state_topic", "guardian/alarm/partitions/%s/state".formatted(id),
                "value_template", "{{ {'armed_away': 'Armado', 'disarmed': 'Desarmado'}.get(value, 'Desconhecido') }}",
                "icon", "mdi:shield-home",
                "expire_after", 15,
                "qos", 1,
                "device", createDevice()
        );

        mqttClient.publishWith()
                .topic(topic)
                .payload(objectMapper.writeValueAsBytes(payload))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Falha no Discovery da partição {}", partition, error);
                    } else {
                        log.info("Discovery publicado para partição {}", partition);
                    }
                });
    }

    private Map<String, Object> createDevice() {
        return Map.of(
                "identifiers", List.of("guardian_intelbras"),
                "name", "Guardian",
                "manufacturer", "Intelbras",
                "model", "AMT 2018 E/EG",
                "sw_version", "7.6"
        );
    }
}