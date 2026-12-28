package com.harlley.guardian.infrastructure.adapter.intelbras.protocol;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum IntelbrasCommand {

    ISEC_MOBILE(0xE9),
    STATUS_PARTIAL(0x5A),
    STATUS_COMPLETE(0x5B);

    private final int code;
}
