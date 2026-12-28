package com.harlley.guardian.domain.model;

public record AlarmZone(
    int number,
    boolean wireless,
    boolean openReported,
    boolean violated,
    boolean bypassed
) { }
