package com.harlley.guardian.infrastructure.adapter.mqtt;

import com.harlley.guardian.application.usecase.ControlAlarmUseCase;
import com.harlley.guardian.domain.enums.AlarmPartition;
import com.hivemq.client.mqtt.MqttClientState;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3Publish;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.ExecutorService;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MqttAlarmCommandSubscriberAdapterTest {

    private static final String TOPIC_A = "guardian/alarm/partitions/a/command";
    private static final String TOPIC_B = "guardian/alarm/partitions/b/command";
    private static final String TOPIC_ALL = "guardian/alarm/command";

    private Mqtt3AsyncClient mqttClient;
    private ControlAlarmUseCase useCase;
    private MqttControlReadiness readiness;
    private MqttAlarmCommandSubscriberAdapter adapter;

    private final Queue<Runnable> tasks = new ArrayDeque<>();

    @BeforeEach
    void setUp() {

        mqttClient = mock(Mqtt3AsyncClient.class);
        useCase = mock(ControlAlarmUseCase.class);

        ExecutorService executor = mock(ExecutorService.class);

        doAnswer(invocation -> {
            tasks.add(invocation.getArgument(0));
            return null;
        }).when(executor).execute(any(Runnable.class));

        when(mqttClient.getState()).thenReturn(MqttClientState.CONNECTED);

        readiness = new MqttControlReadiness();
        readiness.markReady(readiness.generation());

        adapter = new MqttAlarmCommandSubscriberAdapter(
                mqttClient,
                new ObjectMapper(),
                useCase,
                readiness,
                executor
        );

        adapter.subscribe();
    }

    @AfterEach
    void tearDown() {
        adapter.shutdown();
        tasks.clear();
    }

    @Test
    void shouldArmPartitionA() throws Exception {
        adapter.receive(command(TOPIC_A, "ARM_AWAY", System.currentTimeMillis(), false));
        executePendingCommand();

        verify(useCase).arm(AlarmPartition.A);
        verifyNoMoreInteractions(useCase);
    }

    @Test
    void shouldDisarmPartitionB() throws Exception {
        adapter.receive(command(TOPIC_B, "DISARM", System.currentTimeMillis(), false));
        executePendingCommand();
        verify(useCase).disarm(AlarmPartition.B);
    }

    @Test
    void shouldArmAllPartitions() throws Exception {
        adapter.receive(command(TOPIC_ALL, "ARM_AWAY", System.currentTimeMillis(), false));
        executePendingCommand();
        verify(useCase).arm(AlarmPartition.ALL);
    }

    @Test
    void shouldRejectRetainedCommand() {
        adapter.receive(command(TOPIC_A, "ARM_AWAY", System.currentTimeMillis(), true));
        assertRejected();
    }

    @Test
    void shouldRejectExpiredCommand() {
        adapter.receive(command(TOPIC_A, "ARM_AWAY", System.currentTimeMillis() - 30000, false));
        assertRejected();
    }

    @Test
    void shouldRejectFutureCommand() {
        adapter.receive(command(TOPIC_A, "ARM_AWAY", System.currentTimeMillis() + 30000, false));
        assertRejected();
    }

    @Test
    void shouldRejectUnsupportedAction() {
        adapter.receive(command(TOPIC_A, "INVALID", System.currentTimeMillis(), false));
        assertRejected();
    }

    @Test
    void shouldRejectUnknownTopic() {

        adapter.receive(command(
                "guardian/invalid/command",
                "DISARM",
                System.currentTimeMillis(),
                false
        ));
        assertRejected();
    }

    @Test
    void shouldRejectMalformedJson() {
        adapter.receive(message(TOPIC_A, "invalid-json", false));
        assertRejected();
    }

    @Test
    void shouldRejectDuplicateCommand() throws Exception {
        Mqtt3Publish message = command(TOPIC_A, "ARM_AWAY", System.currentTimeMillis(), false);

        adapter.receive(message);
        executePendingCommand();

        adapter.receive(message);

        assertTrue(tasks.isEmpty());
        verify(useCase, times(1)).arm(AlarmPartition.A);
    }

    @Test
    void shouldRejectSimultaneousCommand() throws Exception {
        long now = System.currentTimeMillis();
        adapter.receive(command(TOPIC_A, "ARM_AWAY", now, false));
        adapter.receive(command(TOPIC_B, "DISARM", now + 1, false));

        assertEquals(1, tasks.size());
        executePendingCommand();

        verify(useCase).arm(AlarmPartition.A);
        verifyNoMoreInteractions(useCase);
    }

    @Test
    void shouldRejectCommandWhenControlIsUnavailable() {
        readiness.markOffline();
        adapter.receive(command(TOPIC_A, "ARM_AWAY", System.currentTimeMillis(), false));
        assertRejected();
    }

    @Test
    void shouldCancelCommandAfterConnectionGenerationChanges() {
        adapter.receive(command(TOPIC_A, "ARM_AWAY", System.currentTimeMillis(), false));
        readiness.markOffline();
        readiness.markReady(readiness.generation());

        executePendingCommand();
        verifyNoInteractions(useCase);
    }

    @Test
    void shouldCancelCommandWhenBrokerDisconnects() {
        adapter.receive(command(TOPIC_A, "ARM_AWAY", System.currentTimeMillis(), false));
        when(mqttClient.getState()).thenReturn(MqttClientState.DISCONNECTED);
        executePendingCommand();
        verifyNoInteractions(useCase);
    }

    private void executePendingCommand() {
        assertEquals(1, tasks.size());
        tasks.remove().run();
        assertTrue(tasks.isEmpty());
    }

    private void assertRejected() {
        assertTrue(tasks.isEmpty());
        verifyNoInteractions(useCase);
    }

    private Mqtt3Publish command(String topic, String action, long issuedAt, boolean retain) {
        String payload = """
                {
                    "action": "%s",
                    "issued_at": %d
                }
                """.formatted(action, issuedAt);

        return message(topic, payload, retain);
    }

    private Mqtt3Publish message(String topic, String payload, boolean retain) {
        return Mqtt3Publish.builder()
                .topic(topic)
                .payload(payload.getBytes(StandardCharsets.UTF_8))
                .retain(retain)
                .build();
    }
}