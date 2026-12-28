package com.harlley.guardian.infrastructure.adapter.intelbras.connection;

import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasCommand;
import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasPacket;
import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasStatusRequest;
import com.harlley.guardian.infrastructure.configuration.properties.IntelbrasProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class IntelbrasTcpClient {

    private final IntelbrasProperties properties;

    public IntelbrasPacket queryStatus(String password) throws IOException {

        IntelbrasPacket request = IntelbrasStatusRequest.create(password);

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(properties.host(), properties.port()), 3000);
            log.debug("Conectado à central Intelbras: {}", properties.host());

            try (IntelbrasSession session = new IntelbrasSession(socket)) {
                session.send(request);
                log.debug("Solicitação de status enviada");
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);

                while (System.nanoTime() < deadline) {
                    try {
                        for (IntelbrasPacket response : session.read()) {
                            if (response.command() != IntelbrasCommand.ISEC_MOBILE.getCode()) {
                                continue;
                            }

                            byte[] data = response.data();
                            if (data.length == 1) {
                                throw new IOException("Resposta curta da central: 0x" + "%02X".formatted(Byte.toUnsignedInt(data[0])));
                            }

                            if (data.length != 43) {
                                throw new IOException("Tamanho inesperado do status: " + data.length);
                            }

                            return response;
                        }

                    } catch (SocketTimeoutException ignored) {
                    }
                }
                throw new SocketTimeoutException("Central não respondeu à consulta de status");
            }
        }
    }
}