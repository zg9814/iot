package com.zhongli.yunwei.service;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HJ212FrameDecoderTest {
    private final HJ212FrameDecoder decoder = new HJ212FrameDecoder();

    @Test
    void decodesCompleteFrameWithRequiredCrlf() {
        byte[] packet = packet("ST=21;CN=9015;MN=a123;Flag=8;CP=&&RunMode=1&&");

        HJ212FrameDecoder.FrameBatch result = decoder.drain(packet);

        assertEquals(1, result.frames().size());
        assertArrayEquals(Arrays.copyOf(packet, packet.length - 2), result.frames().get(0));
        assertEquals(0, result.remaining().length);
    }

    @Test
    void preservesSplitFrameHeaderAndCompletesOnNextChunk() {
        byte[] packet = packet("ST=21;CN=9015;MN=a123;Flag=8;CP=&&RunMode=1&&");
        HJ212FrameDecoder.FrameBatch first = decoder.drain(new byte[] {'x', '#'});

        assertEquals(0, first.frames().size());
        assertArrayEquals(new byte[] {'#'}, first.remaining());

        byte[] secondChunk = concat(first.remaining(), Arrays.copyOfRange(packet, 1, packet.length));
        HJ212FrameDecoder.FrameBatch second = decoder.drain(secondChunk);
        assertEquals(1, second.frames().size());
        assertEquals(0, second.remaining().length);
    }

    @Test
    void retainsPartialFrameAndDecodesMultiplePackets() {
        byte[] firstPacket = packet("ST=21;CN=9015;MN=a123;Flag=8;CP=&&RunMode=1&&");
        byte[] secondPacket = packet("ST=21;CN=9015;MN=a002;Flag=8;CP=&&RunMode=1&&");
        int split = firstPacket.length - 5;

        HJ212FrameDecoder.FrameBatch partial = decoder.drain(Arrays.copyOf(firstPacket, split));
        assertEquals(0, partial.frames().size());
        assertEquals(split, partial.remaining().length);

        HJ212FrameDecoder.FrameBatch completed = decoder.drain(concat(
                partial.remaining(), concat(Arrays.copyOfRange(firstPacket, split, firstPacket.length), secondPacket)));
        assertEquals(2, completed.frames().size());
        assertEquals(0, completed.remaining().length);
    }

    @Test
    void rejectsFrameWithoutStandardCrlfTail() {
        byte[] packet = packet("ST=21;CN=9015;MN=a123;Flag=8;CP=&&RunMode=1&&");
        packet[packet.length - 2] = 'x';

        HJ212FrameDecoder.FrameBatch result = decoder.drain(packet);

        assertTrue(result.frames().isEmpty());
    }

    private byte[] packet(String body) {
        byte[] bytes = body.getBytes(StandardCharsets.US_ASCII);
        String packet = "##" + String.format("%04d", bytes.length) + body
                + String.format("%04X", HJ212Service.calcCRC16(bytes)) + "\r\n";
        return packet.getBytes(StandardCharsets.US_ASCII);
    }

    private byte[] concat(byte[] left, byte[] right) {
        byte[] result = Arrays.copyOf(left, left.length + right.length);
        System.arraycopy(right, 0, result, left.length, right.length);
        return result;
    }
}
