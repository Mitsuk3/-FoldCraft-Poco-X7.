package com.tungsten.fcl.ui.multiplayer;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/** Java 8 / Android API 26+ bounded read. No dependency on newer InputStream methods. */
final class PocoBoundedInput {
    private static final int MAX_READ = 1048576;
    private PocoBoundedInput() {}

    static byte[] readAtMost(InputStream in, int limit) throws IOException {
        if (limit < 0 || limit > MAX_READ)
            throw new IllegalArgumentException("Invalid bounded read length");
        byte[] buffer = new byte[limit];
        int offset = 0;
        while (offset < limit) {
            int n = in.read(buffer, offset, limit - offset);
            if (n < 0) break;
            if (n == 0) {
                // Defensive progress for a stream that returns zero from bulk reads.
                int single = in.read();
                if (single < 0) break;
                buffer[offset++] = (byte) single;
            } else {
                if (n > limit - offset) throw new IOException("Invalid stream read");
                offset += n;
            }
        }
        return offset == limit ? buffer : Arrays.copyOf(buffer, offset);
    }
}
