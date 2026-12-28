package com.harlley.guardian.application.usecase;

import com.harlley.guardian.application.port.out.AlarmEventPublisherPort;
import com.harlley.guardian.domain.enums.AlarmEventType;
import com.harlley.guardian.domain.model.AlarmEvent;
import com.harlley.guardian.domain.model.AlarmPanel;
import com.harlley.guardian.domain.model.AlarmZone;

import java.time.Instant;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public class ProcessAlarmEventUseCase {

    private final AlarmEventPublisherPort publisher;

    public ProcessAlarmEventUseCase(AlarmEventPublisherPort publisher) {
        this.publisher = publisher;
    }

    public void execute(AlarmPanel previous, AlarmPanel current) {
        if (previous == null) return;

        Map<Integer, AlarmZone> previousZones = previous.zones()
                .stream()
                .collect(Collectors.toMap(AlarmZone::number, Function.identity()));

        for (AlarmZone zone : current.zones()) {
            AlarmZone oldZone = previousZones.get(zone.number());
            if (oldZone == null) continue;

            processOpening(oldZone, zone, current.observedAt());
            processViolation(oldZone, zone, current.observedAt());
            processBypass(oldZone, zone, current.observedAt());
        }
    }

    private void processOpening(AlarmZone previous, AlarmZone current, Instant observedAt) {
        if (previous.openReported() == current.openReported()) {
            return;
        }
        if (current.openReported()) {
            publish(current, AlarmEventType.ZONE_OPENED, observedAt);
        } else if (!current.wireless()) {
            publish(current, AlarmEventType.ZONE_CLOSED, observedAt);
        }
    }

    private void processViolation(AlarmZone previous, AlarmZone current, Instant observedAt) {
        if (previous.violated() == current.violated()) return;

        publish(current,
                current.violated()
                        ? AlarmEventType.ZONE_VIOLATED
                        : AlarmEventType.ZONE_VIOLATION_CLEARED,
                observedAt
        );
    }

    private void processBypass(AlarmZone previous, AlarmZone current, Instant observedAt) {
        if (previous.bypassed() == current.bypassed()) {
            return;
        }
        publish(current, current.bypassed()
                        ? AlarmEventType.ZONE_BYPASSED
                        : AlarmEventType.ZONE_BYPASS_CLEARED,
                observedAt
        );
    }

    private void publish(AlarmZone zone, AlarmEventType type, Instant observedAt) {
        publisher.publish(new AlarmEvent(zone.number(), zone.wireless(), type, observedAt));
    }
}