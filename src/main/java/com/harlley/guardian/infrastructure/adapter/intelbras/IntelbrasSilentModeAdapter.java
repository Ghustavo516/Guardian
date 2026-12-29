package com.harlley.guardian.infrastructure.adapter.intelbras;

import com.harlley.guardian.application.port.out.AlarmSilentModePort;
import com.harlley.guardian.infrastructure.adapter.intelbras.connection.IntelbrasTcpClient;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class IntelbrasSilentModeAdapter implements AlarmSilentModePort {

    private final IntelbrasTcpClient tcpClient;

    @Value("${guardian.intelbras.programming-password}")
    private String password;

    @Override
    public boolean isEnabled() throws IOException {
        return tcpClient.readSilentMode(password);
    }

    @Override
    public void setEnabled(boolean enabled) throws IOException {
        tcpClient.setSilentMode(password, enabled);
    }
}