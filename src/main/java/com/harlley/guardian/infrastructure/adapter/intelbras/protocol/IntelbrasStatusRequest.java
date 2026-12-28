package com.harlley.guardian.infrastructure.adapter.intelbras.protocol;

import java.nio.charset.StandardCharsets;

public final class IntelbrasStatusRequest {

    private IntelbrasStatusRequest() {}

    public static IntelbrasPacket create(String password) {
        if (password == null || !password.matches("[0-9]{4}|[0-9]{6}")) {
            throw new IllegalArgumentException("A senha deve possuir 4 ou 6 dígitos");
        }

        byte[] credentials = password.getBytes(StandardCharsets.US_ASCII);
        byte[] data = new byte[credentials.length + 3];
        data[0] = 0x21;

        System.arraycopy(credentials, 0, data, 1, credentials.length);
        data[data.length - 2] = (byte) IntelbrasCommand.STATUS_PARTIAL.getCode();
        data[data.length - 1] = 0x21;

        return new IntelbrasPacket(IntelbrasCommand.ISEC_MOBILE.getCode(), data);
    }
}