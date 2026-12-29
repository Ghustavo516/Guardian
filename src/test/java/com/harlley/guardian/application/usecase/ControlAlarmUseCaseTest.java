package com.harlley.guardian.application.usecase;

import com.harlley.guardian.application.port.out.AlarmControlPort;
import com.harlley.guardian.domain.enums.AlarmPartition;
import com.harlley.guardian.domain.model.AlarmPanel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ControlAlarmUseCaseTest {

    private AlarmControlPort port;
    private ControlAlarmUseCase useCase;

    @BeforeEach
    void setUp() {

        port = mock(AlarmControlPort.class);

        useCase = new ControlAlarmUseCase(port, Duration.ofSeconds(5));
    }

    @Test
    void deveArmarSomenteParticaoA() throws Exception {

        when(port.readState()).thenReturn(
                createPanel(false, false),
                createPanel(true, false)
        );

        AlarmPanel result = useCase.arm(AlarmPartition.A);

        assertTrue(result.partitionAArmed());
        assertFalse(result.partitionBArmed());

        verify(port).arm(AlarmPartition.A);
    }

    @Test
    void deveArmarSomenteParticaoB() throws Exception {

        when(port.readState()).thenReturn(
                createPanel(false, false),
                createPanel(false, true)
        );

        AlarmPanel result = useCase.arm(AlarmPartition.B);

        assertFalse(result.partitionAArmed());
        assertTrue(result.partitionBArmed());

        verify(port).arm(AlarmPartition.B);
    }

    @Test
    void deveDesarmarSomenteParticaoB() throws Exception {

        when(port.readState()).thenReturn(
                createPanel(true, true),
                createPanel(true, false)
        );

        AlarmPanel result = useCase.disarm(AlarmPartition.B);

        assertTrue(result.partitionAArmed());
        assertFalse(result.partitionBArmed());

        verify(port).disarm(AlarmPartition.B);
    }

    @Test
    void deveArmarTodasAsParticoes() throws Exception {

        when(port.readState()).thenReturn(
                createPanel(false, false),
                createPanel(true, true)
        );

        AlarmPanel result = useCase.arm(AlarmPartition.ALL);

        assertTrue(result.partitionAArmed());
        assertTrue(result.partitionBArmed());

        verify(port).arm(AlarmPartition.ALL);
    }

    @Test
    void naoDeveEnviarComandoQuandoJaEstiverArmado() throws Exception {

        when(port.readState()).thenReturn(createPanel(false, true));

        AlarmPanel result = useCase.arm(AlarmPartition.B);

        assertTrue(result.partitionBArmed());

        verify(port, never()).arm(any());
    }

    private AlarmPanel createPanel(boolean partitionA, boolean partitionB) {
        return new AlarmPanel(
                "AMT 2018 E/EG",
                "7.6",
                partitionA || partitionB,
                true,
                partitionA,
                partitionB,
                false,
                false,
                false,
                false,
                List.of(),
                Instant.now()
        );
    }
}