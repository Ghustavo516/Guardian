package com.harlley.guardian.domain.model;

import com.harlley.guardian.domain.enums.AlarmEventType;

import java.time.Instant;

public record AlarmEvent (
        int zoneNumber,
        boolean wireless,
        AlarmEventType type,
        Instant observedAt
) { }
