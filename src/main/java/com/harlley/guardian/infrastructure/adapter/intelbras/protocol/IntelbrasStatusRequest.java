package com.harlley.guardian.infrastructure.adapter.intelbras.protocol;

import java.nio.charset.StandardCharsets;

public final class IntelbrasStatusRequest {

    private IntelbrasStatusRequest() {}

    public static IntelbrasPacket create(String password) {
        return createRequest(password, IntelbrasCommand.STATUS_PARTIAL);
    }

    public static IntelbrasPacket createComplete(String password) {
        return createRequest(password, IntelbrasCommand.STATUS_COMPLETE);
    }

    private static IntelbrasPacket createRequest(String password, IntelbrasCommand command) {

        if (password == null || !password.matches("[0-9]{4}|[0-9]{6}")) {
            throw new IllegalArgumentException("A senha deve possuir 4 ou 6 dígitos");
        }

        byte[] credentials = password.getBytes(StandardCharsets.US_ASCII);
        byte[] data = new byte[credentials.length + 3];

        data[0] = 0x21;

        System.arraycopy(credentials, 0, data, 1, credentials.length);

        data[data.length - 2] = (byte) command.getCode();
        data[data.length - 1] = 0x21;
        return new IntelbrasPacket(IntelbrasCommand.ISEC_MOBILE.getCode(), data);
    }
}