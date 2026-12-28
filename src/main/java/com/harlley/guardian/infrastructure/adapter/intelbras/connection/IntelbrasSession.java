package com.harlley.guardian.infrastructure.adapter.intelbras.connection;

import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasDecoder;
import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasEncoder;
import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasPacket;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.time.Instant;
import java.util.List;

public class IntelbrasSession implements AutoCloseable {

    private final Socket socket;
    private final InputStream input;
    private final OutputStream output;

    private final IntelbrasDecoder decoder = new IntelbrasDecoder();

    private final byte[] buffer = new byte[4096];

    private final Instant connectedAt = Instant.now();

    private volatile Instant lastPacketAt;

    public IntelbrasSession(Socket socket) throws IOException {

        this.socket = socket;

        socket.setKeepAlive(true);
        socket.setTcpNoDelay(true);
        socket.setSoTimeout(1000);

        this.input = socket.getInputStream();
        this.output = socket.getOutputStream();
    }

    public List<IntelbrasPacket> read() throws IOException {

        int bytesRead = input.read(buffer);

        if (bytesRead == -1) {
            throw new EOFException("Conexão encerrada pela central");
        }

        List<IntelbrasPacket> packets = decoder.decode(buffer, bytesRead);

        if (!packets.isEmpty()) {
            lastPacketAt = Instant.now();
        }
        return packets;
    }

    public synchronized void send(IntelbrasPacket packet) throws IOException {
        byte[] frame = IntelbrasEncoder.encode(packet);
        output.write(frame);
        output.flush();
    }

    public String getRemoteAddress() {
        return socket.getInetAddress().getHostAddress();
    }

    public Instant getConnectedAt() {
        return connectedAt;
    }

    public Instant getLastPacketAt() {
        return lastPacketAt;
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}