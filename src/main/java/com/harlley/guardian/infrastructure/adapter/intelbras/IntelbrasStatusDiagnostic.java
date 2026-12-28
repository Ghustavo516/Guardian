package com.harlley.guardian.infrastructure.adapter.intelbras;

import com.harlley.guardian.application.usecase.ProcessAlarmEventUseCase;
import com.harlley.guardian.domain.model.AlarmPanel;
import com.harlley.guardian.domain.model.AlarmZone;
import com.harlley.guardian.infrastructure.adapter.intelbras.connection.IntelbrasTcpClient;
import com.harlley.guardian.infrastructure.adapter.intelbras.mapper.IntelbrasStatusMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        prefix = "guardian.intelbras",
        name = "diagnostic-enabled",
        havingValue = "true"
)
public class IntelbrasStatusDiagnostic {

    private final IntelbrasTcpClient tcpClient;
    private final IntelbrasStatusMapper statusMapper;
    private final ProcessAlarmEventUseCase processAlarmEventUseCase;
    private final Map<Integer, AlarmZone> previousZones = new HashMap<>();

    private AlarmPanel previousPanel;
    private boolean suspended;

    @Value("${guardian.intelbras.user-password}")
    private String password;

    @Scheduled(fixedDelayString = "${guardian.intelbras.poll-interval-ms:1000}")
    public void monitor() {

        if (suspended) return;

        try {
            AlarmPanel panel = statusMapper.map(tcpClient.queryStatus(password));
            if (previousPanel == null) {
                log.info("Monitoramento da central iniciado");
            }
            processAlarmEventUseCase.execute(previousPanel, panel);
            previousPanel = panel;

        } catch (IOException | IllegalArgumentException e) {
            previousPanel = null;
            suspended = true;

            log.error("Monitoramento suspenso: {}", e.getMessage());
        }
    }
}