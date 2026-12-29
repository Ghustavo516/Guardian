package com.harlley.guardian.application.usecase;

import com.harlley.guardian.application.port.out.AlarmControlPort;
import com.harlley.guardian.domain.enums.AlarmPartition;
import com.harlley.guardian.domain.model.AlarmPanel;

import java.io.IOException;
import java.time.Duration;
import java.util.Objects;

public class ControlAlarmUseCase {

    private final AlarmControlPort alarmControlPort;
    private final Duration confirmationTimeout;

    private static final long CONFIRMATION_POLL_INTERVAL_MS = 250;

    public ControlAlarmUseCase(AlarmControlPort alarmControlPort, Duration confirmationTimeout) {
        this.alarmControlPort = alarmControlPort;
        this.confirmationTimeout = confirmationTimeout;
    }

    public AlarmPanel arm(AlarmPartition partition) throws IOException, InterruptedException {
        return execute(partition, true);
    }

    public AlarmPanel disarm(AlarmPartition partition) throws IOException, InterruptedException {
        return execute(partition, false);
    }

    private synchronized AlarmPanel execute(AlarmPartition partition, boolean armed) throws IOException, InterruptedException {
        Objects.requireNonNull(partition, "Partição obrigatória");
        AlarmPanel current = alarmControlPort.readState();

        if (!current.partitioned() && partition != AlarmPartition.ALL) {
            throw new IllegalArgumentException("A central não está particionada");
        }

        if (hasDesiredState(current, partition, armed)) {
            return current;
        }

        if (armed) {
            alarmControlPort.arm(partition);
        } else {
            alarmControlPort.disarm(partition);
        }
        long deadline = System.nanoTime() + confirmationTimeout.toNanos();

        while (System.nanoTime() < deadline) {
            AlarmPanel updated = alarmControlPort.readState();
            if (hasDesiredState(updated, partition, armed)) {
                return updated;
            }
            Thread.sleep(CONFIRMATION_POLL_INTERVAL_MS);
        }
        throw new IOException("Comando enviado, mas o estado da partição não foi confirmado");
    }

    private boolean hasDesiredState(AlarmPanel panel, AlarmPartition partition, boolean armed) {
        if (!panel.partitioned()) {
            return partition == AlarmPartition.ALL && panel.armed() == armed;
        }

        return switch (partition) {
            case A -> panel.partitionAArmed() == armed;
            case B -> panel.partitionBArmed() == armed;
            case ALL -> panel.partitionAArmed() == armed && panel.partitionBArmed() == armed;
        };
    }
}