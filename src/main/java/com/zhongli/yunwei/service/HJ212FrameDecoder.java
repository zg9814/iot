package com.zhongli.yunwei.service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class HJ212FrameDecoder {
    static final int MAX_DATA_LENGTH = 1024;

    FrameBatch drain(byte[] buffer) {
        List<byte[]> frames = new ArrayList<>();
        int cursor = 0;

        while (cursor < buffer.length) {
            int start = findFrameStart(buffer, cursor);
            if (start < 0) {
                int remainingStart = buffer.length > 0 && buffer[buffer.length - 1] == '#'
                        ? buffer.length - 1 : buffer.length;
                return new FrameBatch(frames, Arrays.copyOfRange(buffer, remainingStart, buffer.length));
            }
            cursor = start;
            if (buffer.length - cursor < 6) break;

            String lengthText = new String(buffer, cursor + 2, 4, StandardCharsets.US_ASCII);
            int dataLength;
            try {
                dataLength = Integer.parseInt(lengthText);
            } catch (NumberFormatException e) {
                cursor++;
                continue;
            }
            if (dataLength < 0 || dataLength > MAX_DATA_LENGTH) {
                cursor++;
                continue;
            }

            int frameEnd = cursor + 6 + dataLength + 4;
            int packetEnd = frameEnd + 2;
            if (buffer.length < packetEnd) break;
            if (buffer[frameEnd] != '\r' || buffer[frameEnd + 1] != '\n') {
                cursor++;
                continue;
            }

            frames.add(Arrays.copyOfRange(buffer, cursor, frameEnd));
            cursor = packetEnd;
        }

        return new FrameBatch(frames, Arrays.copyOfRange(buffer, cursor, buffer.length));
    }

    private int findFrameStart(byte[] buffer, int from) {
        for (int i = from; i < buffer.length - 1; i++) {
            if (buffer[i] == '#' && buffer[i + 1] == '#') return i;
        }
        return -1;
    }

    record FrameBatch(List<byte[]> frames, byte[] remaining) {
    }
}
