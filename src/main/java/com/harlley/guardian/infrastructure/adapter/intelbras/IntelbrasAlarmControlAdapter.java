package com.harlley.guardian.infrastructure.adapter.intelbras;

import com.harlley.guardian.application.port.out.AlarmControlPort;
import com.harlley.guardian.domain.enums.AlarmPartition;
import com.harlley.guardian.domain.model.AlarmPanel;
import com.harlley.guardian.infrastructure.adapter.intelbras.connection.IntelbrasTcpClient;
import com.harlley.guardian.infrastructure.adapter.intelbras.mapper.IntelbrasStatusMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class IntelbrasAlarmControlAdapter implements AlarmControlPort {

    private final IntelbrasTcpClient tcpClient;
    private final IntelbrasStatusMapper statusMapper;

    @Value("${guardian.intelbras.user-password}")
    private String password;

    @Override
    public void arm(AlarmPartition partition) throws IOException {
        tcpClient.arm(password, partition);
    }

    @Override
    public void disarm(AlarmPartition partition) throws IOException {
        tcpClient.disarm(password, partition);
    }

    @Override
    public AlarmPanel readState() throws IOException {
        return statusMapper.map(tcpClient.queryStatus(password));
    }
}