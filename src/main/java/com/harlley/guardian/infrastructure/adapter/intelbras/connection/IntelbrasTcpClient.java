package com.harlley.guardian.infrastructure.adapter.intelbras.connection;

import com.harlley.guardian.domain.enums.AlarmPartition;
import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasCommand;
import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasMobileRequest;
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
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class IntelbrasTcpClient {

    private static final int ACK = 0xFE;
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int RESPONSE_TIMEOUT_SECONDS = 5;

    private static final int BEEP_MASK = 0x04;
    private static final int PROGRAMMING_CRC_POLYNOMIAL = 0x8005;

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

    private void executeControlCommand(String password, IntelbrasCommand command, AlarmPartition partition) throws IOException {

        IntelbrasPacket request = IntelbrasMobileRequest.createControl(password, command, partition);

        long startedAt = System.nanoTime();
        IntelbrasPacket response = exchange(request);
        byte[] data = response.data();

        if (data.length != 1) {
            throw new IOException("Resposta inesperada ao comando: " + command);
        }

        int responseCode = Byte.toUnsignedInt(data[0]);
        if (responseCode != ACK) {
            throw new IOException("Comando não confirmado: " + command + " | Resposta: 0x" + "%02X".formatted(responseCode));
        }

        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);

        log.info("Comando {} aceito pela central | Partição: {} | ACK em {} ms", command, partition, elapsedMs);
    }

    public synchronized boolean readSilentMode(String password) throws IOException {
        return configureSilentMode(password, null);
    }

    public synchronized void setSilentMode(String password, boolean enabled) throws IOException {
        configureSilentMode(password, enabled);
    }

    /*
     * Protocolo identificado na captura da AMT 2018 E/EG.
     * Requer ISEC_PROGRAM(0xE7) no enum IntelbrasCommand.
     * Validar primeiro a leitura na central antes de habilitar a escrita.
     */
    private boolean configureSilentMode(String password, Boolean enabled) throws IOException {
        byte[] credentials = encodeProgrammingPassword(password);

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(properties.host(), properties.port()), CONNECT_TIMEOUT_MS);

            try (IntelbrasSession session = new IntelbrasSession(socket)) {
                // Inicialização da sessão de programação.
                exchangeProgramming(session, 0x10, 0x90);

                // Autenticação da sessão de programação.
                exchangeProgramming(session, 0x11, 0x50, credentials);

                try {
                    // Consulta autenticada.
                    exchangeProgramming(session, 0x17, 0x97);
                    byte[] configuration = readBeepConfiguration(session);
                    boolean silentMode = (configuration[0] & BEEP_MASK) == 0;

                    // Somente leitura.
                    if (enabled == null) {
                        return silentMode;
                    }

                    // A configuração já possui o estado desejado.
                    if (silentMode == enabled) {
                        return silentMode;
                    }

                    // Modifica exclusivamente o bit responsável pelo bipe.
                    if (enabled) {
                        configuration[0] &= (byte) ~BEEP_MASK;
                    } else {
                        configuration[0] |= (byte) BEEP_MASK;
                    }

                    // Grava a configuração preservando os demais bits.
                    byte[] acknowledgement = exchangeProgramming(
                            session,
                            0x13,
                            0x93,
                            (byte) 0x02,
                            (byte) 0xA3,
                            (byte) 0x02,
                            configuration[0],
                            configuration[1]
                    );

                    if (acknowledgement.length != 2 || acknowledgement[0] != (byte) 0x02 || acknowledgement[1] != (byte) 0xA3) {
                        throw new IOException("Escrita da configuração não confirmada");
                    }

                    // Confirma a gravação consultando novamente a central.
                    byte[] confirmed = readBeepConfiguration(session);
                    if (!Arrays.equals(configuration, confirmed)) {
                        throw new IOException("Configuração do bipe não confirmada");
                    }

                    boolean confirmedSilentMode = (confirmed[0] & BEEP_MASK) == 0;
                    log.info("Modo silencioso confirmado pela central: {}", confirmedSilentMode ? "Ativado" : "Desativado");
                    return confirmedSilentMode;

                } finally {
                    try {
                        session.send(createProgrammingPacket(0x15));
                    } catch (IOException e) {
                        log.debug("Não foi possível enviar o encerramento da sessão");
                    }
                }
            } finally {
                Arrays.fill(credentials, (byte) 0);
            }
        }
    }

    private byte[] readBeepConfiguration(IntelbrasSession session) throws IOException {

        byte[] configuration = exchangeProgramming(
                session,
                0x12,
                0x92,
                (byte) 0x02,
                (byte) 0xA3,
                (byte) 0x02
        );

        if (configuration.length != 2) {
            throw new IOException("Tamanho inválido da configuração do bipe: " + configuration.length);
        }
        return configuration;
    }

    private byte[] encodeProgrammingPassword(String password) {

        if (password == null || !password.matches("[0-9]{6}")) {
            throw new IllegalArgumentException("A senha de programação deve possuir 6 dígitos");
        }

        return new byte[]{
                (byte) Integer.parseInt(password.substring(0, 2), 16),
                (byte) Integer.parseInt(password.substring(2, 4), 16),
                (byte) Integer.parseInt(password.substring(4, 6), 16),
                (byte) 0x34
        };
    }

    private IntelbrasPacket createProgrammingPacket(int command, byte... arguments) {

        int length = arguments.length + 1;
        byte[] data = new byte[length + 3];

        data[0] = (byte) length;
        data[1] = (byte) command;

        System.arraycopy(arguments, 0, data, 2, arguments.length);

        int crc = calculateProgrammingCrc(data, length + 1);

        data[data.length - 2] = (byte) (crc >>> 8);
        data[data.length - 1] = (byte) crc;
        return new IntelbrasPacket(IntelbrasCommand.ISEC_PROGRAM.getCode(), data);
    }

    private byte[] exchangeProgramming(IntelbrasSession session, int command, int expectedResponse, byte... arguments) throws IOException {

        IntelbrasPacket request = createProgrammingPacket(command, arguments);
        session.send(request);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(RESPONSE_TIMEOUT_SECONDS);

        while (System.nanoTime() < deadline) {
            try {
                for (IntelbrasPacket response : session.read()) {
                    if (response.command() != IntelbrasCommand.ISEC_PROGRAM.getCode()) {
                        continue;
                    }

                    byte[] data = response.data();
                    if (data.length < 4) {
                        throw new IOException("Resposta de programação inválida");
                    }

                    int length = Byte.toUnsignedInt(data[0]);
                    if (length < 1 || data.length != length + 3) {
                        throw new IOException("Tamanho inválido da resposta de programação");
                    }

                    int receivedCrc = (Byte.toUnsignedInt(data[data.length - 2]) << 8) | Byte.toUnsignedInt(data[data.length - 1]);

                    int calculatedCrc = calculateProgrammingCrc(data, data.length - 2);

                    if (receivedCrc != calculatedCrc) {
                        throw new IOException("CRC inválido na resposta de programação");
                    }

                    int responseCommand = Byte.toUnsignedInt(data[1]);

                    if (responseCommand != expectedResponse) {
                        throw new IOException(
                                "Comando de programação não confirmado"
                                        + " | Esperado: 0x%02X".formatted(expectedResponse)
                                        + " | Recebido: 0x%02X".formatted(responseCommand)
                        );
                    }
                    return Arrays.copyOfRange(data, 2, data.length - 2);
                }
            } catch (SocketTimeoutException ignored) {
            }
        }

        throw new SocketTimeoutException("Central não respondeu ao comando de programação: 0x" + "%02X".formatted(command));
    }

    private int calculateProgrammingCrc(byte[] data, int length) {
        int crc = 0;

        for (int i = 0; i < length; i++) {
            crc ^= Byte.toUnsignedInt(data[i]) << 8;
            for (int bit = 0; bit < 8; bit++) {
                if ((crc & 0x8000) != 0) {
                    crc = ((crc << 1) ^ PROGRAMMING_CRC_POLYNOMIAL) & 0xFFFF;
                } else {
                    crc = (crc << 1) & 0xFFFF;
                }
            }
        }
        return crc;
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
                    } catch (SocketTimeoutException ignored) {}
                }
                throw new SocketTimeoutException("Central não respondeu à requisição");
            }
        }
    }
}