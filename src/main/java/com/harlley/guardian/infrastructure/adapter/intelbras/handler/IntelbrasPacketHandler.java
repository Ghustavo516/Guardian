package com.harlley.guardian.infrastructure.adapter.intelbras.handler;

import com.harlley.guardian.infrastructure.adapter.intelbras.connection.IntelbrasSession;
import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasPacket;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Slf4j
@Component
public class IntelbrasPacketHandler {

    public void handle(IntelbrasSession session, IntelbrasPacket packet) throws IOException {
        log.info("Pacote recebido | Central: {} | Comando: 0x{} | Dados: {} bytes",
                session.getRemoteAddress(),
                "%02X".formatted(packet.command()),
                packet.data().length
        );
    }
}
