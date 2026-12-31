package com.tungsten.fcl.ui.multiplayer;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class PocoPackRangesTest {
    private static int checks;

    private static void ok(boolean value, String what) {
        checks++;
        if (!value) throw new AssertionError("Check " + checks + ": " + what);
    }

    public static void main(String[] args) {
        int c = 524288;
        ok(PocoPackRanges.chunkCount(1, c) == 1, "um byte");
        ok(PocoPackRanges.chunkCount(c, c) == 1, "exato");
        ok(PocoPackRanges.chunkCount(c + 1L, c) == 2, "sobra");
        ok(PocoPackRanges.chunkCount(0, c) == 0, "vazio");
        ok(PocoPackRanges.chunkLength(c + 10L, c, 1) == 10, "última parte");
        ok(PocoPackRanges.chunkLength(c + 10L, c, 2) == 0, "fora");
        long pack = 96L * 1048576 - 7;
        ok(PocoPackRanges.all(pack, c).size() == PocoPackRanges.chunkCount(pack, c), "todas");
        List<Integer> one = PocoPackRanges.chunksFor(Collections.singletonList(new long[]{c - 1, 2}), pack, c);
        ok(one.equals(Arrays.asList(0, 1)), "atravessa a borda " + one);
        List<Integer> many = PocoPackRanges.chunksFor(Arrays.asList(new long[]{10, 5}, new long[]{3L * c, c}, new long[]{20, 1}), pack, c);
        ok(many.equals(Arrays.asList(0, 3)), "junta e ordena " + many);
        ok(PocoPackRanges.chunksFor(Collections.singletonList(new long[]{100, 0}), pack, c).isEmpty(), "tamanho zero");
        List<Integer> tail = PocoPackRanges.chunksFor(Collections.singletonList(new long[]{pack - 1, 1}), pack, c);
        ok(tail.size() == 1 && tail.get(0) == PocoPackRanges.chunkCount(pack, c) - 1, "último byte");
        for (long[] bad : new long[][]{{-1, 1}, {pack, 1}, {pack - 1, 2}, {0, -1}, {Long.MAX_VALUE, 1}}) {
            boolean thrown = false;
            try {
                PocoPackRanges.chunksFor(Collections.singletonList(bad), pack, c);
            } catch (IllegalArgumentException expected) {
                thrown = true;
            }
            ok(thrown, "recusa " + bad[0] + "+" + bad[1]);
        }
        System.out.println("PocoPackRangesTest: " + checks + " checks OK");
    }
}
