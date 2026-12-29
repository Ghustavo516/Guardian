package com.harlley.guardian.infrastructure.adapter.intelbras;

import com.harlley.guardian.infrastructure.adapter.intelbras.connection.IntelbrasTcpClient;
import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasPacket;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        prefix = "guardian.intelbras",
        name = "complete-status-diagnostic-enabled",
        havingValue = "true"
)
public class IntelbrasCompleteStatusDiagnostic {

    private final IntelbrasTcpClient tcpClient;

    @Value("${guardian.intelbras.user-password}")
    private String password;

    @EventListener(ApplicationReadyEvent.class)
    public void execute() {

        try {
            IntelbrasPacket response = tcpClient.queryCompleteStatus(password);

            log.info("Status completo recebido");
            log.info("Comando: 0x{}", "%02X".formatted(response.command()));
            log.info("Quantidade de bytes: {}", response.data().length);

        } catch (IOException | IllegalArgumentException e) {
            log.error("Falha na consulta de status completo: {}", e.getMessage());
        }
    }
}