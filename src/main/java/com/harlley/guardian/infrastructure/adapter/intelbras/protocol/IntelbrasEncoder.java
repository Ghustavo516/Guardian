package com.harlley.guardian.infrastructure.adapter.intelbras.protocol;

public final class IntelbrasEncoder {

    private IntelbrasEncoder() {}

    public static byte[] encode(IntelbrasPacket packet) {

        byte[] data = packet.data();
        byte[] frame = new byte[data.length + 3];

        frame[0] = (byte) packet.length();
        frame[1] = (byte) packet.command();

        System.arraycopy(data, 0, frame, 2, data.length);
        frame[frame.length - 1] = IntelbrasChecksum.calculate(frame, frame.length - 1);
        return frame;
    }
}