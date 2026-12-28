package com.harlley.guardian.infrastructure.adapter.intelbras.protocol;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

public class IntelbrasProtocolTest {

    @Test
    void shouldEncodePacket(){
        IntelbrasPacket packet = new IntelbrasPacket(0xD1, new byte[]{0x10});
        byte[] frame = IntelbrasEncoder.encode(packet);
        assertEquals("02d1103c", HexFormat.of().formatHex(frame));
    }

    @Test
    void shouldDecodePacket() throws IOException{
        byte[] frame = HexFormat.of().parseHex("02D1103C");
        IntelbrasDecoder decoder = new IntelbrasDecoder();

        var packets = decoder.decode(frame, frame.length);
        assertEquals(1, packets.size());
        assertEquals(0xD1, packets.getFirst().command());
        assertArrayEquals(new byte[]{0x10}, packets.getFirst().data());
    }

    @Test
    void shouldRejectInvalidChecksum(){
        byte[] frame = HexFormat.of().parseHex("02D11000");
        IntelbrasDecoder decoder = new IntelbrasDecoder();
        assertThrows(IOException.class, () -> decoder.decode(frame, frame.length));
    }

    @Test
    void shouldDecodeFragmentedPacket() throws IOException {
        IntelbrasDecoder decoder = new IntelbrasDecoder();
        assertTrue(decoder.decode(HexFormat.of().parseHex("02D1"), 2).isEmpty());
        assertEquals(1, decoder.decode(HexFormat.of().parseHex("103C"), 2).size());
    }
}
