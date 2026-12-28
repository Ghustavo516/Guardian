package com.harlley.guardian.infrastructure.adapter.intelbras.protocol;

import com.harlley.guardian.domain.enums.AlarmPartition;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

public final class IntelbrasMobileRequest {

    private IntelbrasMobileRequest() {}

    public static IntelbrasPacket create(String password, IntelbrasCommand command) {
        if (command != IntelbrasCommand.STATUS_PARTIAL && command != IntelbrasCommand.STATUS_COMPLETE) {
            throw new IllegalArgumentException("Comando de consulta inválido");
        }
        return build(password, command, new byte[0]);
    }

    public static IntelbrasPacket createControl(String password, IntelbrasCommand command, AlarmPartition partition) {
        Objects.requireNonNull(partition, "Partição obrigatória");
        if (command != IntelbrasCommand.ARM && command != IntelbrasCommand.DISARM) {
            throw new IllegalArgumentException("Comando de controle inválido");
        }

        byte[] arguments = switch (partition) {
            case A -> new byte[]{0x41};
            case B -> new byte[]{0x42};
            case ALL -> new byte[0];
        };
        return build(password, command, arguments);
    }

    private static IntelbrasPacket build(String password, IntelbrasCommand command, byte[] arguments) {

        if (password == null || !password.matches("[0-9]{4}|[0-9]{6}")) {
            throw new IllegalArgumentException("A senha deve possuir 4 ou 6 dígitos");
        }

        byte[] credentials = password.getBytes(StandardCharsets.US_ASCII);
        byte[] data = new byte[credentials.length + arguments.length + 3];

        int index = 0;
        data[index++] = 0x21;

        System.arraycopy(credentials, 0, data, index, credentials.length);
        index += credentials.length;
        data[index++] = (byte) command.getCode();

        System.arraycopy(arguments, 0, data, index, arguments.length);
        index += arguments.length;
        data[index] = 0x21;

        return new IntelbrasPacket(IntelbrasCommand.ISEC_MOBILE.getCode(), data);
    }
}