package com.harlley.guardian.infrastructure.adapter.intelbras.mapper;

import com.harlley.guardian.domain.model.AlarmPanel;
import com.harlley.guardian.domain.model.AlarmZone;
import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasCommand;
import com.harlley.guardian.infrastructure.adapter.intelbras.protocol.IntelbrasPacket;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Component
public class IntelbrasStatusMapper {

    public AlarmPanel map(IntelbrasPacket packet) {
        byte[] data = packet.data();
        validate(packet, data);
        int firmware = Byte.toUnsignedInt(data[19]);

        String firmwareVersion = "%X.%X".formatted(
                firmware >> 4,
                firmware & 0x0F
        );

        return new AlarmPanel(
                "AMT 2018 E/EG",
                firmwareVersion,

                isBitSet(data[22], 3),
                Byte.toUnsignedInt(data[20]) == 1,
                isBitSet(data[21], 0),
                isBitSet(data[21], 1),

                isBitSet(data[37], 2),
                isBitSet(data[28], 0),
                isBitSet(data[28], 1),
                isBitSet(data[32], 3),

                mapZones(data),
                Instant.now()
        );
    }

    private List<AlarmZone> mapZones(byte[] data) {

        List<AlarmZone> zones = new ArrayList<>();
        for (int zone = 1; zone <= 48; zone++) {

            // As zonas 19 a 24 não são utilizadas neste modelo.
            if (zone > 18 && zone < 25) {
                continue;
            }

            int byteIndex = (zone - 1) / 8;
            int bitIndex = (zone - 1) % 8;

            zones.add(new AlarmZone(
                    zone,
                    zone >= 25,
                    isBitSet(data[byteIndex], bitIndex),
                    isBitSet(data[byteIndex + 6], bitIndex),
                    isBitSet(data[byteIndex + 12], bitIndex)
            ));
        }
        return zones;
    }

    private boolean isBitSet(byte value, int bit) {
        return (Byte.toUnsignedInt(value) & (1 << bit)) != 0;
    }

    private void validate(IntelbrasPacket packet, byte[] data) {
        if (packet.command() != IntelbrasCommand.ISEC_MOBILE.getCode()) {
            throw new IllegalArgumentException("Comando inválido");
        }
        if (data.length != 43) {
            throw new IllegalArgumentException("Tamanho de status inválido: " + data.length);
        }
        if (Byte.toUnsignedInt(data[18]) != 0x1E) {
            throw new IllegalArgumentException("Modelo de central incompatível");
        }
    }
}