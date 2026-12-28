package com.harlley.guardian.infrastructure.adapter.mqtt;

import com.harlley.guardian.infrastructure.configuration.properties.MqttProperties;
import com.hivemq.client.mqtt.MqttClient;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

@Slf4j
@Configuration
@ConditionalOnProperty(
        prefix = "guardian.mqtt",
        name = "enabled",
        havingValue = "true"
)
public class MqttClientConfiguration {

    @Bean(destroyMethod = "disconnect")
    public Mqtt3AsyncClient mqttClient(MqttProperties properties) throws Exception {
        if (properties.username().isBlank() || properties.password().isBlank()) {
            throw new IllegalArgumentException("Credenciais MQTT não configuradas");
        }

        var builder = MqttClient.builder()
                .useMqttVersion3()
                .identifier(properties.clientId())
                .serverHost(properties.host())
                .serverPort(properties.port())
                .automaticReconnectWithDefaultConfig();

        if (properties.tlsEnabled()) {
            builder.useSslWithDefaultConfig();
        }

        Mqtt3AsyncClient client = builder.buildAsync();

        client.connectWith()
                .cleanSession(true)
                .simpleAuth()
                .username(properties.username())
                .password(properties.password().getBytes(StandardCharsets.UTF_8))
                .applySimpleAuth()
                .send()
                .get(5, TimeUnit.SECONDS);

        log.info(
                "Conectado ao broker MQTT: {}:{}",
                properties.host(),
                properties.port()
        );
        return client;
    }
}