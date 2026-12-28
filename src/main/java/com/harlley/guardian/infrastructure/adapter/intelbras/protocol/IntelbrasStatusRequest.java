package com.harlley.guardian.infrastructure.adapter.intelbras.protocol;

public final class IntelbrasStatusRequest {

    private IntelbrasStatusRequest() {}

    public static IntelbrasPacket create(String password) {
        return IntelbrasMobileRequest.create(password, IntelbrasCommand.STATUS_PARTIAL);
    }
}