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

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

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

        synchronizeZones();
        removeBypassedZonesDiscovery();

        // Monitoramento
        publishAlarmStateDiscovery();
        publishPartitionDiscovery("A");
        publishPartitionDiscovery("B");

        // Disponibilidade do controle
        publishControlOffline();

        // Monitoramento da Central
        publishDiagnosticsDiscovery();
        publishSilentModeDiscovery();

        // Painéis de controle
        publishAlarmControlDiscovery("a", "Controle Partição A");
        publishAlarmControlDiscovery("b", "Controle Partição B");
        publishAlarmControlDiscovery("all", "Controle Geral");
    }

    private void publishZoneDiscovery(int zone) {

        String topic = "homeassistant/event/guardian/zone_%d/config".formatted(zone);

        Map<String, Object> payload = Map.of(
                "name", "Zona " + zone,
                "unique_id", "guardian_zone_" + zone,
                "availability_topic", "guardian/alarm/availability",
                "state_topic", "guardian/alarm/zones/%d/event".formatted(zone),
                "json_attributes_topic", zoneMetadataTopic(zone),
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

        publishZoneMetadata(zone, () -> {});
    }

    private String zoneMetadataTopic(int zone) {
        return "guardian/alarm/diagnostics/zone_%d_metadata".formatted(zone);
    }

    private void publishZoneMetadata(int zone, Runnable onFailure) {
        Map<String, Object> metadata = Map.of(
                "guardian_source", "guardian_intelbras",
                "guardian_zone", zone
        );

        mqttClient.publishWith()
                .topic(zoneMetadataTopic(zone))
                .payload(objectMapper.writeValueAsBytes(metadata))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        onFailure.run();
                        log.error("Falha ao publicar metadados da zona {}", zone, error);
                    }
                });
    }

    private void publishAlarmStateDiscovery() {

        String topic = "homeassistant/sensor/guardian/alarm_state/config";

        Map<String, Object> payload = Map.of(
                "name", "Estado do alarme",
                "unique_id", "guardian_alarm_state",
                "availability_topic", "guardian/alarm/availability",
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
                "availability_topic", "guardian/alarm/availability",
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

    private void publishAlarmControlDiscovery(String partition, String name) {

        boolean general = "all".equals(partition);

        String baseTopic = general
                ? "guardian/alarm"
                : "guardian/alarm/partitions/" + partition;

        String stateTopic = general
                ? "guardian/alarm/control/state"
                : baseTopic + "/state";

        String topic = "homeassistant/alarm_control_panel/guardian/partition_%s/config".formatted(partition);

        Map<String, Object> payload = Map.ofEntries(
                Map.entry("name", name),
                Map.entry("unique_id", "guardian_control_" + partition),
                Map.entry("state_topic", stateTopic),
                Map.entry("command_topic", baseTopic + "/command"),
                Map.entry("availability_mode", "all"),
                Map.entry("availability", List.of(
                        Map.of("topic", "guardian/alarm/availability"),
                        Map.of("topic", "guardian/alarm/control/availability")
                )),
                Map.entry("supported_features", List.of("arm_away")),
                Map.entry("payload_arm_away", "ARM_AWAY"),
                Map.entry("payload_disarm", "DISARM"),
                Map.entry("code_arm_required", false),
                Map.entry("code_disarm_required", false),
                Map.entry("command_template", "{\"action\":\"{{ action }}\",\"issued_at\":{{ (as_timestamp(now()) * 1000) | int }}}"),
                Map.entry("qos", 1),
                Map.entry("retain", false),
                Map.entry("device", createDevice())
        );

        mqttClient.publishWith()
                .topic(topic)
                .payload(objectMapper.writeValueAsBytes(payload))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Falha no Discovery do controle {}", partition, error);
                    } else {
                        log.info("Discovery publicado: {}", name);
                    }
                });
    }

    private void publishDiagnosticDiscovery(String id, String name, String deviceClass, String icon) {

        String topic = "homeassistant/binary_sensor/guardian/%s/config".formatted(id);

        Map<String, Object> payload = Map.ofEntries(
                Map.entry("name", name),
                Map.entry("unique_id", "guardian_diagnostic_" + id),
                Map.entry("state_topic", "guardian/alarm/diagnostics/" + id),
                Map.entry("availability_topic", "guardian/alarm/availability"),
                Map.entry("device_class", deviceClass),
                Map.entry("entity_category", "diagnostic"),
                Map.entry("payload_on", "ON"),
                Map.entry("payload_off", "OFF"),
                Map.entry("expire_after", 15),
                Map.entry("icon", icon),
                Map.entry("qos", 1),
                Map.entry("device", createDevice())
        );

        mqttClient.publishWith()
                .topic(topic)
                .payload(objectMapper.writeValueAsBytes(payload))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Falha no Discovery: {}", name, error);
                    } else {
                        log.info("Discovery publicado: {}", name);
                    }
                });
    }

    private void publishDiagnosticsDiscovery() {
        publishDiagnosticDiscovery("siren", "Sirene", "running", "mdi:alarm-bell");
        publishDiagnosticDiscovery("power_failure", "Falha de energia", "problem", "mdi:power-plug-off");
        publishDiagnosticDiscovery("battery_low", "Bateria baixa", "battery", "mdi:battery-alert");
        publishDiagnosticDiscovery("communication_failure", "Falha de comunicação", "problem", "mdi:lan-disconnect");
    }

    private void publishSilentModeDiscovery() {

        String topic = "homeassistant/switch/guardian/silent_mode/config";

        Map<String, Object> payload = Map.ofEntries(
                Map.entry("name", "Modo silencioso"),
                Map.entry("unique_id", "guardian_silent_mode"),
                Map.entry("icon", "mdi:volume-off"),

                Map.entry("state_topic", "guardian/alarm/silent/state"),
                Map.entry("command_topic", "guardian/alarm/silent/command"),

                Map.entry("payload_on", "ON"),
                Map.entry("payload_off", "OFF"),
                Map.entry("state_on", "ON"),
                Map.entry("state_off", "OFF"),

                Map.entry("availability_mode", "all"),
                Map.entry("availability", List.of(
                        Map.of("topic", "guardian/alarm/availability"),
                        Map.of("topic", "guardian/alarm/silent/availability")
                )),

                Map.entry("optimistic", false),
                Map.entry("retain", false),
                Map.entry("qos", 1),
                Map.entry("device", createDevice())
        );

        mqttClient.publishWith()
                .topic(topic)
                .payload(objectMapper.writeValueAsBytes(payload))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Falha no Discovery do modo silencioso", error);
                    } else {
                        log.info("Discovery do modo silencioso publicado");
                    }
                });
    }

    private void removeBypassedZonesDiscovery() {
        clearRetainedTopic(
                "homeassistant/sensor/guardian/bypassed_zones/config",
                () -> {}
        );
        clearRetainedTopic(
                "guardian/alarm/diagnostics/bypassed_zones",
                () -> {}
        );
    }

    private void publishBypassedSensorDiscovery(int zone, Runnable onFailure) {
        String id = "active_bypass_" + zone;

        // Resolve o nome atual da entidade no Home Assistant, sem cadastro duplicado.
        String valueTemplate = """
                {%- set ns = namespace(sensor='Aguardando identificação') -%}
                {%- for entity in states.event -%}
                    {%- if entity.attributes.get('guardian_source') == 'guardian_intelbras'
                          and entity.attributes.get('guardian_zone') == %d -%}
                        {%- set ns.sensor = entity.name -%}
                    {%- endif -%}
                {%- endfor -%}
                {{ ns.sensor }}
                """.formatted(zone);

        Map<String, Object> payload = Map.ofEntries(
                Map.entry("name", "Anulado"),
                Map.entry("unique_id", "guardian_" + id),
                Map.entry("state_topic", "guardian/alarm/diagnostics/" + id),
                Map.entry("value_template", valueTemplate),
                Map.entry("availability_topic", "guardian/alarm/availability"),
                Map.entry("entity_category", "diagnostic"),
                Map.entry("icon", "mdi:shield-off-outline"),
                Map.entry("expire_after", 15),
                Map.entry("qos", 1),
                Map.entry("device", createDevice())
        );

        mqttClient.publishWith()
                .topic("homeassistant/sensor/guardian/" + id + "/config")
                .payload(objectMapper.writeValueAsBytes(payload))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        onFailure.run();
                        log.error("Falha no Discovery da anulação da zona {}", zone, error);
                    }
                });
    }

    private void removeBypassedSensorDiscovery(int zone, Runnable onFailure) {
        String id = "active_bypass_" + zone;

        clearRetainedTopic(
                "homeassistant/sensor/guardian/" + id + "/config",
                onFailure
        );
        clearRetainedTopic(
                "guardian/alarm/diagnostics/" + id,
                onFailure
        );
    }

    private void clearRetainedTopic(String topic, Runnable onFailure) {
        mqttClient.publishWith()
                .topic(topic)
                .payload(new byte[0])
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        onFailure.run();
                        log.error("Falha ao limpar tópico {}", topic, error);
                    }
                });
    }

    public void synchronizeBypassedSensors(
            Set<Integer> bypassedZones,
            Runnable onFailure) {

        if (!mqttClient.getState().isConnected()) {
            onFailure.run();
            return;
        }

        // Usa tópicos novos, distintos dos diagnósticos legados removidos no startup.
        for (int zone = 1; zone <= 48; zone++) {
            if (bypassedZones.contains(zone) && isValidZone(zone)) {
                publishZoneMetadata(zone, onFailure);
                publishBypassedSensorDiscovery(zone, onFailure);
            } else {
                removeBypassedSensorDiscovery(zone, onFailure);
            }
        }
    }

    private void removeZoneBypassDiscovery(int zone) {
        String topic = "homeassistant/binary_sensor/guardian/zone_%d_bypassed/config".formatted(zone);

        mqttClient.publishWith()
                .topic(topic)
                .payload(new byte[0])
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Falha ao remover diagnóstico da zona {}", zone, error);
                    }
                });
    }

    private List<Integer> resolveConfiguredZones() {
        if ("all".equalsIgnoreCase(configuredZones.trim())) {
            return IntStream.rangeClosed(1, 48)
                    .filter(this::isValidZone)
                    .boxed()
                    .toList();
        }

        return Arrays.stream(configuredZones.split(","))
                .map(String::trim)
                .map(Integer::parseInt)
                .peek(zone -> {
                    if (!isValidZone(zone)) {
                        throw new IllegalArgumentException("Zona inválida: " + zone);
                    }
                })
                .distinct()
                .sorted()
                .toList();
    }

    private void removeZoneDiscovery(int zone) {
        String topic = "homeassistant/event/guardian/zone_%d/config".formatted(zone);

        mqttClient.publishWith()
                .topic(topic)
                .payload(new byte[0])
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Falha ao remover Discovery da zona {}", zone, error);
                    }
                });
    }

    private void synchronizeZones() {
        List<Integer> selectedZones = resolveConfiguredZones();

        for (int zone = 1; zone <= 48; zone++) {
            if (selectedZones.contains(zone)) {
                publishZoneDiscovery(zone);
            } else {
                removeZoneDiscovery(zone);
                clearRetainedTopic(zoneMetadataTopic(zone), () -> {});
            }

            // Remove apenas entidades de anulação dos formatos antigos.
            removeZoneBypassDiscovery(zone);
            clearRetainedTopic(
                    "homeassistant/binary_sensor/guardian/active_bypass_%d/config".formatted(zone),
                    () -> {}
            );
        }
        log.info("Discovery sincronizado. Zonas selecionadas: {}", selectedZones);
    }

    private boolean isValidZone(int zone) {
        return (zone >= 1 && zone <= 18)
                || (zone >= 25 && zone <= 48);
    }

    private void publishControlOffline() {

        mqttClient.publishWith()
                .topic("guardian/alarm/control/availability")
                .payload("offline".getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .send();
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