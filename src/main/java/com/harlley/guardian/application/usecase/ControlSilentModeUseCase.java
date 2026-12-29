package com.harlley.guardian.application.usecase;

import com.harlley.guardian.application.port.out.AlarmSilentModePort;

import java.io.IOException;

public class ControlSilentModeUseCase {

    private final AlarmSilentModePort alarmSilentModePort;

    public ControlSilentModeUseCase(AlarmSilentModePort alarmSilentModePort) {
        this.alarmSilentModePort = alarmSilentModePort;
    }

    public boolean isEnabled() throws IOException {
        return alarmSilentModePort.isEnabled();
    }

    public synchronized boolean setEnabled(boolean enabled) throws IOException {

        boolean current = alarmSilentModePort.isEnabled();

        if (current == enabled) {
            return current;
        }

        alarmSilentModePort.setEnabled(enabled);
        boolean confirmed = alarmSilentModePort.isEnabled();

        if (confirmed != enabled) {
            throw new IOException("Não foi possível confirmar o modo silencioso");
        }
        return confirmed;
    }
}