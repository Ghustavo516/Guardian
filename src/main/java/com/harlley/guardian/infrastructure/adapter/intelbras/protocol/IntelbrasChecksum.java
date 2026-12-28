package com.harlley.guardian.infrastructure.adapter.intelbras.protocol;

public final class IntelbrasChecksum {

    private IntelbrasChecksum() {}

    public static byte calculate(byte[] data, int length) {

        int checksum = 0;

        for (int i = 0; i < length; i++) {
            checksum ^= Byte.toUnsignedInt(data[i]);
        }
        return (byte) (checksum ^ 0xFF);
    }

    public static boolean validate(byte[] frame) {

        if (frame == null || frame.length < 3) {
            return false;
        }
        byte expected = calculate(frame, frame.length - 1);
        return expected == frame[frame.length - 1];
    }
}