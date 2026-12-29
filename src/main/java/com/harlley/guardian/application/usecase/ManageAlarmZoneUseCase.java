package com.harlley.guardian.application.usecase;

import com.harlley.guardian.application.port.out.AdminPinVerifierPort;
import com.harlley.guardian.application.port.out.AlarmZoneManagementPort;

import java.io.IOException;

public class ManageAlarmZoneUseCase {

    private final AdminPinVerifierPort pinVerifier;
    private final AlarmZoneManagementPort zoneManagement;

    public ManageAlarmZoneUseCase(AdminPinVerifierPort pinVerifier,
                                  AlarmZoneManagementPort zoneManagement) {
        this.pinVerifier = pinVerifier;
        this.zoneManagement = zoneManagement;
    }

    public void bypass(int zoneNumber, String pin) throws IOException {
        execute(zoneNumber, pin, true);
    }

    public void reactivate(int zoneNumber, String pin) throws IOException {
        execute(zoneNumber, pin, false);
    }

    private synchronized void execute(int zoneNumber, String pin, boolean bypassed) throws IOException {
        if (!pinVerifier.verify(pin)) {
            throw new SecurityException("Autorização administrativa negada");
        }

        validateZone(zoneNumber);
        boolean currentState = zoneManagement.isBypassed(zoneNumber);

        if (currentState == bypassed) {
            return;
        }

        zoneManagement.setBypassed(zoneNumber, bypassed);
        boolean confirmedState = zoneManagement.isBypassed(zoneNumber);

        if (confirmedState != bypassed) {
            throw new IOException("Não foi possível confirmar a operação na zona " + zoneNumber);
        }
    }

    private void validateZone(int zoneNumber) {
        boolean valid = (zoneNumber >= 1 && zoneNumber <= 18) || (zoneNumber >= 25 && zoneNumber <= 48);

        if (!valid) {
            throw new IllegalArgumentException("Número de zona inválido: " + zoneNumber);
        }
    }
}