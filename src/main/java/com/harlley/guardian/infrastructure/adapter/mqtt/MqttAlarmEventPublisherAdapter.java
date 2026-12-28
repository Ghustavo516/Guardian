package com.harlley.guardian.infrastructure.adapter.mqtt;

import com.harlley.guardian.application.port.out.AlarmEventPublisherPort;
import com.harlley.guardian.domain.model.AlarmEvent;
import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.Locale;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        prefix = "guardian.mqtt",
        name = "enabled",
        havingValue = "true"
)
public class MqttAlarmEventPublisherAdapter implements AlarmEventPublisherPort {

    private final Mqtt3AsyncClient mqttClient;
    private final ObjectMapper objectMapper;

    @Override
    public void publish(AlarmEvent event) {
        log.info("Evento recebido pelo adapter MQTT: {} | Zona: {}", event.type(), event.zoneNumber());

        if (!mqttClient.getState().isConnected()) {
            log.warn("MQTT indisponível. Evento não publicado: {}", event.type());
            return;
        }

        if (!mqttClient.getState().isConnected()) {
            log.warn("MQTT indisponível. Evento não publicado: {}", event.type());
            return;
        }

        String topic = "guardian/alarm/zones/%d/event".formatted(event.zoneNumber());

        Map<String, Object> payload = Map.of(
                "zone", event.zoneNumber(),
                "event_type", event.type().name().toLowerCase(Locale.ROOT),
                "wireless", event.wireless(),
                "observed_at", event.observedAt().toString()
        );

        mqttClient.publishWith()
                .topic(topic)
                .payload(objectMapper.writeValueAsBytes(payload))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(false)
                .send()
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Falha ao publicar evento MQTT", error);
                    } else {
                        log.info("Evento MQTT publicado: {}", topic);
                    }
                });
    }
}