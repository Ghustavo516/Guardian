package com.harlley.guardian.infrastructure.adapter.intelbras.protocol;

public record IntelbrasPacket(int command, byte[] data) {

public IntelbrasPacket {

        if (command < 0 || command > 255) {
            throw new IllegalArgumentException("Comando inválido");
        }

        if (data == null || data.length > 200) {
            throw new IllegalArgumentException("Dados inválidos");
        }
        data = data.clone();
    }

    @Override
    public byte[] data() {
        return data.clone();
    }

    public int length() {
        return data.length + 1;
    }
}