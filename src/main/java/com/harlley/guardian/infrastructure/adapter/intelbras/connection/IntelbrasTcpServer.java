package com.harlley.guardian.infrastructure.adapter.intelbras.connection;

import com.harlley.guardian.infrastructure.configuration.properties.IntelbrasProperties;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.EOFException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;

import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasPacket;
import com.harlley.guardian.infrastructure.adapter.intelbras.handler.IntelbrasPacketHandler;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "guardian.intelbras", name = "receiver-enabled", havingValue = "true")
public class IntelbrasTcpServer {

    private final IntelbrasProperties properties;
    private final IntelbrasPacketHandler packetHandler;

    private ServerSocket serverSocket;
    private Thread serverThread;
    private InetAddress allowedAddress;

    private volatile boolean running;

    @PostConstruct
    public void start() throws IOException {
        allowedAddress = InetAddress.getByName(properties.host());
        serverSocket = new ServerSocket();
        try {
            serverSocket.bind(new InetSocketAddress(properties.bindAddress(), properties.port()));
        } catch (IOException e) {
            serverSocket.close();
            throw e;
        }

        running = true;
        serverThread = Thread.ofPlatform()
                .name("intelbras-tcp-server")
                .daemon(false)
                .start(this::listen);

        log.info("Servidor TCP iniciado na porta {}", properties.port());
        log.info("Aguardando conexão da central Intelbras: {}", properties.host());
    }

    private void listen() {

        while (running) {
            try (Socket socket = serverSocket.accept()) {

                if (!isAllowed(socket)) {
                    log.warn("Conexão rejeitada: {}", socket.getInetAddress().getHostAddress());
                    continue;
                }

                log.info("Central Intelbras conectada: {}", socket.getInetAddress().getHostAddress());
                handleConnection(socket);

            } catch (IOException e) {
                if (running) {
                    log.error("Erro na comunicação TCP", e);
                }
            }
        }
    }

    private boolean isAllowed(Socket socket) {
        return allowedAddress.equals(socket.getInetAddress());
    }

    private void handleConnection(Socket socket) throws IOException {
        try (IntelbrasSession session = new IntelbrasSession(socket)) {
            while (running) {
                try {
                    for (IntelbrasPacket packet : session.read()) {
                        packetHandler.handle(session, packet);
                    }
                } catch (SocketTimeoutException ignored) {
                    // Aguarda novos dados.
                } catch (EOFException e) {
                    break;
                }
            }
        } finally {
            log.info("Central Intelbras desconectada");
        }
    }

    @PreDestroy
    public void stop() {
        running = false;

        try {
            if (serverSocket != null) {
                serverSocket.close();
            }
            if (serverThread != null) {
                serverThread.join(2000);
            }

        } catch (IOException e) {
            log.error("Erro ao encerrar servidor TCP", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        log.info("Servidor TCP encerrado");
    }
}