package com.harlley.guardian.infrastructure.adapter.mqtt;

import com.harlley.guardian.application.usecase.ControlAlarmUseCase;
import com.harlley.guardian.domain.enums.AlarmPartition;
import com.hivemq.client.mqtt.MqttClient;
import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfSystemProperty(
        named = "guardian.mqtt.it",
        matches = "true"
)
class MqttAlarmCommandIntegrationTest {

    @Test
    void shouldReceiveCommandFromRealBroker() throws Exception {

        Mqtt3AsyncClient subscriber = createClient("test-subscriber");
        Mqtt3AsyncClient publisher = createClient("test-publisher");

        ControlAlarmUseCase useCase = mock(ControlAlarmUseCase.class);
        MqttControlReadiness readiness = new MqttControlReadiness();

        MqttAlarmCommandSubscriberAdapter adapter =
                new MqttAlarmCommandSubscriberAdapter(
                        subscriber,
                        new ObjectMapper(),
                        useCase,
                        readiness
                );

        try {
            connect(subscriber);
            connect(publisher);

            adapter.subscribe();

            waitUntilReady(readiness);

            String payload = """
                    {
                        "action": "ARM_AWAY",
                        "issued_at": %d
                    }
                    """.formatted(System.currentTimeMillis());

            publisher.publishWith()
                    .topic("guardian/alarm/partitions/b/command")
                    .payload(payload.getBytes(StandardCharsets.UTF_8))
                    .qos(MqttQos.AT_LEAST_ONCE)
                    .retain(false)
                    .send()
                    .get(5, TimeUnit.SECONDS);

            verify(useCase, timeout(5000))
                    .arm(AlarmPartition.B);

        } finally {
            adapter.shutdown();
            disconnect(publisher);
            disconnect(subscriber);
        }
    }

    private Mqtt3AsyncClient createClient(String clientId) {

        return MqttClient.builder()
                .useMqttVersion3()
                .identifier(clientId)
                .serverHost("127.0.0.1")
                .serverPort(18883)
                .buildAsync();
    }

    private void connect(Mqtt3AsyncClient client) throws Exception {

        client.connectWith()
                .cleanSession(true)
                .simpleAuth()
                .username("guardian-test")
                .password("guardian-test-only".getBytes(StandardCharsets.UTF_8))
                .applySimpleAuth()
                .send()
                .get(5, TimeUnit.SECONDS);
    }

    private void disconnect(Mqtt3AsyncClient client) throws Exception {

        if (client.getState().isConnected()) {
            client.disconnect().get(5, TimeUnit.SECONDS);
        }
    }

    private void waitUntilReady(MqttControlReadiness readiness)
            throws InterruptedException {

        long deadline = System.nanoTime()
                + TimeUnit.SECONDS.toNanos(5);

        while (!readiness.isReady() && System.nanoTime() < deadline) {
            Thread.sleep(25);
        }

        assertTrue(readiness.isReady(),
                "As inscrições MQTT não foram confirmadas");
    }
}