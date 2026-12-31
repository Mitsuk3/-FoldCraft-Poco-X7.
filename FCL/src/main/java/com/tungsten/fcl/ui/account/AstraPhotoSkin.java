package com.tungsten.fcl.ui.account;

import java.util.Arrays;

/**
 * Monta uma skin 64x64 (modelo clássico) com as cores de uma foto do rosto: pele, cabelo, olhos e roupa.
 * Roda no próprio celular, sem rede. Não é um retrato: só leva as cores para o boneco.
 */
public final class AstraPhotoSkin {
    public static final int SIZE = 64;

    public static final class Palette {
        public final int skin, hair, eye, shirt, pants, shoes;
        Palette(int skin, int hair, int eye, int shirt, int pants, int shoes) {
            this.skin = skin; this.hair = hair; this.eye = eye; this.shirt = shirt; this.pants = pants; this.shoes = shoes;
        }
    }

    private AstraPhotoSkin() {}

    /** Lê as cores da foto (ARGB, w x h), pensando num rosto mais ou menos no centro. */
    public static Palette palette(int[] px, int w, int h) {
        if (px == null || w < 8 || h < 8 || px.length < w * h) throw new IllegalArgumentException("foto");
        int skin = median(px, w, h, 0.36, 0.42, 0.64, 0.66, true);
        if (skin == 0) skin = median(px, w, h, 0.38, 0.45, 0.62, 0.62, false);
        int hair = median(px, w, h, 0.28, 0.03, 0.72, 0.18, false);
        if (close(hair, skin)) hair = shade(skin, 0.45);
        int eye = darkest(px, w, h, 0.32, 0.38, 0.68, 0.50);
        if (luma(eye) > 110) eye = 0xFF3B2A20;
        int shirt = median(px, w, h, 0.22, 0.86, 0.78, 0.99, false);
        if (close(shirt, skin)) shirt = 0xFF2F6FB0;
        int pants = mix(shade(shirt, 0.55), 0xFF2B3550, 0.5);
        int shoes = 0xFF3A3A3A;
        return new Palette(opaque(skin), opaque(hair), opaque(eye), opaque(shirt), opaque(pants), shoes);
    }

    /** A skin pronta, 64x64 ARGB. */
    public static int[] render(Palette p) {
        int[] s = new int[SIZE * SIZE];
        int hairDark = shade(p.hair, 0.85), skinDark = shade(p.skin, 0.88), mouth = shade(p.skin, 0.7);
        int shirtSide = shade(p.shirt, 0.86), pantsSide = shade(p.pants, 0.86);
        // Cabeça: tudo pele, depois cabelo em cima, atrás e nas laterais.
        fill(s, 0, 0, 32, 16, p.skin);
        fill(s, 8, 0, 8, 8, p.hair);          // topo
        fill(s, 24, 8, 8, 8, p.hair);         // nuca
        fill(s, 0, 8, 8, 3, p.hair);          // lateral direita, em cima
        fill(s, 0, 8, 3, 6, p.hair);
        fill(s, 16, 8, 8, 3, p.hair);         // lateral esquerda, em cima
        fill(s, 21, 8, 3, 6, p.hair);
        fill(s, 8, 8, 8, 2, p.hair);          // franja
        set(s, 8, 10, p.hair);
        set(s, 15, 10, p.hair);
        fill(s, 9, 11, 2, 1, hairDark);       // sobrancelhas
        fill(s, 13, 11, 2, 1, hairDark);
        set(s, 9, 12, 0xFFFFFFFF);            // olhos
        set(s, 10, 12, p.eye);
        set(s, 13, 12, p.eye);
        set(s, 14, 12, 0xFFFFFFFF);
        fill(s, 11, 13, 2, 1, skinDark);      // nariz
        fill(s, 11, 14, 2, 1, mouth);         // boca
        // Tronco.
        fill(s, 16, 16, 24, 16, p.shirt);
        fill(s, 16, 20, 4, 12, shirtSide);
        fill(s, 28, 20, 4, 12, shirtSide);
        // Braço direito: manga em cima, pele embaixo.
        fill(s, 40, 16, 16, 16, p.skin);
        fill(s, 44, 16, 4, 4, p.shirt);
        fill(s, 40, 20, 16, 4, p.shirt);
        // Braço esquerdo.
        fill(s, 32, 48, 16, 16, p.skin);
        fill(s, 36, 48, 4, 4, p.shirt);
        fill(s, 32, 52, 16, 4, p.shirt);
        // Pernas: calça e sapato.
        fill(s, 0, 16, 16, 16, p.pants);
        fill(s, 0, 20, 4, 12, pantsSide);
        fill(s, 8, 16, 4, 4, p.shoes);
        fill(s, 0, 29, 16, 3, p.shoes);
        fill(s, 16, 48, 16, 16, p.pants);
        fill(s, 24, 52, 4, 12, pantsSide);
        fill(s, 24, 48, 4, 4, p.shoes);
        fill(s, 16, 61, 16, 3, p.shoes);
        // Textura leve, sempre igual para a mesma foto.
        int seed = p.skin ^ (p.hair * 31) ^ (p.shirt * 17);
        for (int i = 0; i < s.length; i++) {
            if (s[i] == 0 || s[i] == 0xFFFFFFFF || s[i] == p.eye) continue;
            seed = seed * 1103515245 + 12345;
            double f = 0.95 + ((seed >>> 16) & 255) / 255.0 * 0.1;
            s[i] = shade(s[i], f);
        }
        return s;
    }

    public static int[] fromPhoto(int[] px, int w, int h) {
        return render(palette(px, w, h));
    }

    private static void fill(int[] s, int x, int y, int w, int h, int c) {
        for (int j = y; j < y + h; j++) for (int i = x; i < x + w; i++) s[j * SIZE + i] = c;
    }

    private static void set(int[] s, int x, int y, int c) {
        s[y * SIZE + x] = c;
    }

    private static int median(int[] px, int w, int h, double x0, double y0, double x1, double y1, boolean skinOnly) {
        int ax = (int) (w * x0), ay = (int) (h * y0), bx = Math.max(ax + 1, (int) (w * x1)), by = Math.max(ay + 1, (int) (h * y1));
        int step = Math.max(1, (int) Math.sqrt((double) (bx - ax) * (by - ay) / 4000.0));
        int n = 0;
        int[] r = new int[((bx - ax) / step + 1) * ((by - ay) / step + 1)], g = new int[r.length], b = new int[r.length];
        for (int y = ay; y < by && y < h; y += step) {
            for (int x = ax; x < bx && x < w; x += step) {
                int c = px[y * w + x];
                if ((c >>> 24) < 128) continue;
                int cr = (c >> 16) & 255, cg = (c >> 8) & 255, cb = c & 255;
                if (skinOnly && !(cr > 60 && cr >= cg && cg >= cb - 10 && cr - cb > 12)) continue;
                r[n] = cr; g[n] = cg; b[n] = cb; n++;
            }
        }
        if (n == 0) return 0;
        return 0xFF000000 | (mid(r, n) << 16) | (mid(g, n) << 8) | mid(b, n);
    }

    private static int darkest(int[] px, int w, int h, double x0, double y0, double x1, double y1) {
        int ax = (int) (w * x0), ay = (int) (h * y0), bx = (int) (w * x1), by = (int) (h * y1);
        int best = 0xFF3B2A20, bestLuma = 999;
        for (int y = ay; y < by && y < h; y++) {
            for (int x = ax; x < bx && x < w; x++) {
                int c = px[y * w + x];
                int l = luma(c);
                if (l < bestLuma && l > 8) { bestLuma = l; best = c; }
            }
        }
        return best;
    }

    private static int mid(int[] a, int n) {
        int[] c = Arrays.copyOf(a, n);
        Arrays.sort(c);
        return c[n / 2];
    }

    static int luma(int c) {
        return (((c >> 16) & 255) * 299 + ((c >> 8) & 255) * 587 + (c & 255) * 114) / 1000;
    }

    private static boolean close(int a, int b) {
        int dr = ((a >> 16) & 255) - ((b >> 16) & 255), dg = ((a >> 8) & 255) - ((b >> 8) & 255), db = (a & 255) - (b & 255);
        return dr * dr + dg * dg + db * db < 900;
    }

    static int shade(int c, double f) {
        int r = clamp(((c >> 16) & 255) * f), g = clamp(((c >> 8) & 255) * f), b = clamp((c & 255) * f);
        return (c & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    private static int mix(int a, int b, double t) {
        int r = clamp(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = clamp(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = clamp((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private static int opaque(int c) {
        return c | 0xFF000000;
    }

    private static int clamp(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v)));
    }
}
