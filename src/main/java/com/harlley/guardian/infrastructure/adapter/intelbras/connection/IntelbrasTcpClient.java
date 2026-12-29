package com.harlley.guardian.infrastructure.adapter.intelbras.connection;

import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasCommand;
import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasMobileRequest;
import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasPacket;
import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasStatusRequest;
import com.harlley.guardian.infrastructure.configuration.properties.IntelbrasProperties;
import com.harlley.guardian.domain.enums.AlarmPartition;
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

    private static final int ACK = 0xFE;
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int RESPONSE_TIMEOUT_SECONDS = 5;

    private final IntelbrasProperties properties;

    public synchronized IntelbrasPacket queryStatus(String password) throws IOException {
        IntelbrasPacket request = IntelbrasStatusRequest.create(password);
        IntelbrasPacket response = exchange(request);
        byte[] data = response.data();

        if (data.length == 1) {
            throw new IOException("Resposta curta da central: 0x" + "%02X".formatted(Byte.toUnsignedInt(data[0])));
        }
        if (data.length != 43) {
            throw new IOException("Tamanho inesperado do status: " + data.length);
        }
        return response;
    }

    public synchronized IntelbrasPacket queryCompleteStatus(String password) throws IOException {

        IntelbrasPacket request = IntelbrasStatusRequest.createComplete(password);
        IntelbrasPacket response = exchange(request);
        byte[] data = response.data();

        if (data.length == 1) {
            throw new IOException("Resposta curta da central: 0x" + "%02X".formatted(Byte.toUnsignedInt(data[0])));
        }
        if (data.length == 0) {
            throw new IOException("Resposta vazia da central");
        }
        return response;
    }

    public synchronized void arm(String password, AlarmPartition partition) throws IOException {
        executeControlCommand(password, IntelbrasCommand.ARM, partition);
    }

    public synchronized void disarm(String password, AlarmPartition partition) throws IOException {
        executeControlCommand(password, IntelbrasCommand.DISARM, partition);
    }

    private void executeControlCommand(
            String password,
            IntelbrasCommand command,
            AlarmPartition partition
    ) throws IOException {

        IntelbrasPacket request =
                IntelbrasMobileRequest.createControl(password, command, partition);

        long startedAt = System.nanoTime();

        IntelbrasPacket response = exchange(request);

        byte[] data = response.data();

        if (data.length != 1) {
            throw new IOException("Resposta inesperada ao comando: " + command);
        }

        int responseCode = Byte.toUnsignedInt(data[0]);

        if (responseCode != ACK) {
            throw new IOException(
                    "Comando não confirmado: " + command
                            + " | Resposta: 0x" + "%02X".formatted(responseCode)
            );
        }

        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(
                System.nanoTime() - startedAt
        );

        log.info(
                "Comando {} aceito pela central | Partição: {} | ACK em {} ms",
                command,
                partition,
                elapsedMs
        );
    }

    private IntelbrasPacket exchange(IntelbrasPacket request) throws IOException {

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(properties.host(), properties.port()), CONNECT_TIMEOUT_MS);

            try (IntelbrasSession session = new IntelbrasSession(socket)) {
                session.send(request);
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(RESPONSE_TIMEOUT_SECONDS);

                while (System.nanoTime() < deadline) {
                    try {
                        for (IntelbrasPacket response : session.read()) {

                            if (response.command() == IntelbrasCommand.ISEC_MOBILE.getCode()) {
                                return response;
                            }
                        }
                    } catch (SocketTimeoutException ignored) {
                    }
                }
                throw new SocketTimeoutException("Central não respondeu à requisição");
            }
        }
    }
}