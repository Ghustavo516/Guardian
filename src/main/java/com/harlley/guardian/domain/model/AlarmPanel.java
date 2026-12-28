package com.harlley.guardian.domain.model;

import java.time.Instant;
import java.util.List;

public record AlarmPanel (
    String model,
    String firmware,
    boolean armed,
    boolean partitioned,
    boolean partitionAArmed,
    boolean partitionBArmed,
    boolean sirenActive,
    boolean powerFailure,
    boolean batteryLow,
    boolean communicationFailure,
    List<AlarmZone> zones,
    Instant observedAt
) {

    public AlarmPanel {
        zones = List.copyOf(zones);
    }
}
