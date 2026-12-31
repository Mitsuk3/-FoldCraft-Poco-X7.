package com.tungsten.fcl.ui.multiplayer;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** Chunk math for the room pack: which fixed-size parts cover a set of byte ranges. Pure Java. */
final class PocoPackRanges {
    private PocoPackRanges() {}

    static int chunkCount(long bytes, int chunk) {
        if (bytes <= 0 || chunk <= 0) return 0;
        return (int) ((bytes + chunk - 1) / chunk);
    }

    /** Length of part {@code index}; the last one may be shorter. */
    static int chunkLength(long bytes, int chunk, int index) {
        long start = (long) index * chunk;
        if (index < 0 || start >= bytes) return 0;
        return (int) Math.min(chunk, bytes - start);
    }

    /**
     * @param ranges pairs {start, length} inside a pack of {@code bytes} bytes
     * @return sorted part indexes that cover every range
     * @throws IllegalArgumentException if a range falls outside the pack
     */
    static List<Integer> chunksFor(List<long[]> ranges, long bytes, int chunk) {
        if (chunk <= 0 || bytes <= 0) throw new IllegalArgumentException("pack");
        TreeSet<Integer> set = new TreeSet<>();
        for (long[] range : ranges) {
            long start = range[0], length = range[1];
            if (start < 0 || length < 0 || start > bytes || length > bytes - start)
                throw new IllegalArgumentException("range");
            if (length == 0) continue;
            int first = (int) (start / chunk), last = (int) ((start + length - 1) / chunk);
            for (int i = first; i <= last; i++) set.add(i);
        }
        return new ArrayList<>(set);
    }

    static List<Integer> all(long bytes, int chunk) {
        int count = chunkCount(bytes, chunk);
        List<Integer> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) list.add(i);
        return list;
    }
}
