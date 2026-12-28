package com.harlley.guardian.infrastructure.adapter.intelbras.protocol;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class IntelbrasDecoder {

    private static final int MAX_FRAME_SIZE = 203;
    private final byte[] frame = new byte[MAX_FRAME_SIZE];

    private int position;
    private int expectedLength;

    public List<IntelbrasPacket> decode(byte[] buffer, int bytesRead) throws IOException {

        List<IntelbrasPacket> packets = new ArrayList<>();

        for (int i = 0; i < bytesRead; i++) {

            if (position == 0) {
                int length = Byte.toUnsignedInt(buffer[i]);

                if (length < 1 || length > 201) {
                    throw new IOException("Tamanho de pacote inválido");
                }
                expectedLength = length + 2;
            }

            frame[position++] = buffer[i];
            if (position == expectedLength) {

                byte[] completeFrame = Arrays.copyOf(
                        frame,
                        expectedLength
                );

                if (!IntelbrasChecksum.validate(completeFrame)) {
                    throw new IOException("Checksum inválido");
                }

                int command = Byte.toUnsignedInt(completeFrame[1]);

                byte[] data = Arrays.copyOfRange(
                        completeFrame,
                        2,
                        expectedLength - 1
                );

                packets.add(new IntelbrasPacket(command, data));
                position = 0;
                expectedLength = 0;
            }
        }
        return packets;
    }
}