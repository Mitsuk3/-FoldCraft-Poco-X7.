package com.tungsten.fcl.control.view;

public class AutoResolutionTest {
    private static int checks;

    private static void ok(boolean value, String what) {
        checks++;
        if (!value) throw new AssertionError("Check " + checks + ": " + what);
    }

    public static void main(String[] args) {
        int[][] areas = {{2712, 1220}, {2632, 1220}, {2400, 1080}, {2296, 1080}, {1920, 1080},
                {1600, 720}, {1280, 720}, {2560, 1600}, {2000, 1200}, {1100, 520}, {2800, 1264}};
        double[] scales = {1.0, .9, .8, .75, .6, .5, .45};
        for (int[] a : areas) {
            for (double s : scales) {
                for (int min : new int[]{AutoResolution.DEFAULT_MIN_GUI_HEIGHT, AutoResolution.ROOMY_MIN_GUI_HEIGHT}) {
                    AutoResolution.Choice c = AutoResolution.pick(a[0], a[1], s, min);
                    String id = a[0] + "x" + a[1] + "@" + s + "/" + min;
                    ok(c != null, id);
                    ok(c.height <= Math.round(a[1] * s), id + " altura dentro do teto");
                    ok(c.width > 0 && c.height > 0, id + " positivo");
                    double ratio = c.width / (double) c.height, area = a[0] / (double) a[1];
                    ok(Math.abs(ratio - area) / area < 0.01, id + " mesma proporção " + ratio + " " + area);
                    ok(c.guiScale == AutoResolution.vanillaGuiScale(c.width, c.height), id + " escala igual à do jogo");
                    if (c.tuned) {
                        ok(c.height % c.guiScale == 0 && c.width % c.guiScale == 0, id + " múltiplos inteiros");
                        ok(c.guiHeight() >= min, id + " interface alta o bastante " + c.guiHeight());
                        ok(c.guiWidth() >= 320, id + " interface larga o bastante");
                    }
                }
            }
        }
        // POCO X7 em tela cheia, paisagem.
        AutoResolution.Choice poco = AutoResolution.pick(2712, 1220, 1.0, AutoResolution.DEFAULT_MIN_GUI_HEIGHT);
        ok(poco.tuned && poco.guiScale == 4 && poco.height == 1196 && poco.width == 2660, "poco " + poco.width + "x" + poco.height);
        // Sem ajuste, 1220 de altura daria escala 5 e só 244 de interface: telas de mods ficam cortadas.
        ok(AutoResolution.vanillaGuiScale(2712, 1220) == 5, "vanilla poco");
        AutoResolution.Choice hot = AutoResolution.pick(2712, 1220, .8, AutoResolution.DEFAULT_MIN_GUI_HEIGHT);
        ok(hot.tuned && hot.guiScale == 3 && hot.guiHeight() >= 270, "poco quente");
        ok(AutoResolution.pick(0, 1220, 1, 270) == null, "não medido");
        AutoResolution.Choice tiny = AutoResolution.pick(500, 250, 1, 270);
        ok(!tiny.tuned && tiny.height == 250, "tela pequena usa a escala como está");
        AutoResolution.Choice nan = AutoResolution.pick(2400, 1080, Double.NaN, 0);
        ok(nan.tuned && nan.guiHeight() >= 270, "escala inválida volta para 1.0");
        System.out.println("AutoResolutionTest: " + checks + " checks OK");
    }
}
