package com.harlley.guardian.infrastructure.adapter.intelbras;

import com.harlley.guardian.application.port.out.AlarmPanelStatePublisherPort;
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

import java.io.EOFException;
import java.io.IOException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.Optional;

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
    private final Optional<AlarmPanelStatePublisherPort> panelStatePublisher;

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
                log.info("Modelo: {}", panel.model());
                log.info("Firmware: {}", panel.firmware());
                log.info("Alarme ativado: {}", panel.armed());
                log.info("Quantidade de zonas: {}", panel.zones().size());
            }

            panelStatePublisher.ifPresent(publisher -> publisher.publish(panel));
            processAlarmEventUseCase.execute(previousPanel, panel);

            if (previousPanel == null
                    || previousPanel.partitionAArmed() != panel.partitionAArmed()
                    || previousPanel.partitionBArmed() != panel.partitionBArmed()) {

                log.info("Central particionada: {}", panel.partitioned());
                log.info("Partição A ativada: {}", panel.partitionAArmed());
                log.info("Partição B ativada: {}", panel.partitionBArmed());
            }

            previousPanel = panel;
        } catch (SocketTimeoutException | SocketException | EOFException e) {
            previousPanel = null;
            panelStatePublisher.ifPresent(AlarmPanelStatePublisherPort::unavailable);
            log.warn("Falha temporária na comunicação com a central: {}", e.getMessage());
        } catch (IOException | IllegalArgumentException e) {
            previousPanel = null;
            suspended = true;
            panelStatePublisher.ifPresent(AlarmPanelStatePublisherPort::unavailable);
            log.error("Monitoramento suspenso por erro inesperado", e);
        }
    }
}