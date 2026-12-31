package com.tungsten.fcl.control.view;

/**
 * Escolhe a resolução de renderização a partir da área real do jogo na tela.
 *
 * <p>A área vem do tamanho medido do TextureView, que já desconta recorte da câmera,
 * barras do sistema e orientação. A escolha mantém a mesma proporção da área, limita a
 * altura pela escala atual (escala da janela, Smart FPS e controle térmico) e procura
 * uma altura em que a escala automática de interface do Minecraft dê um número inteiro
 * com espaço vertical suficiente para telas grandes de mods (como as do JoJo).
 * Largura e altura saem múltiplas da escala de interface, então cada pixel da interface
 * corresponde a um número inteiro de pixels do jogo e o toque cai no mesmo lugar.</p>
 *
 * <p>Classe sem dependências do Android para poder ser testada fora do aparelho.</p>
 */
public final class AutoResolution {
    /** Altura mínima da interface do Minecraft (em pixels de interface) no modo automático. */
    public static final int DEFAULT_MIN_GUI_HEIGHT = 270;
    /** Opção "interface menor": sobra mais espaço para telas altas de mods. */
    public static final int ROOMY_MIN_GUI_HEIGHT = 320;
    private static final int MAX_GUI_SCALE = 16;

    private AutoResolution() {}

    public static final class Choice {
        public final int width;
        public final int height;
        public final int guiScale;
        /** Falso quando nenhuma altura atende ao mínimo e a escala foi usada como está. */
        public final boolean tuned;

        Choice(int width, int height, int guiScale, boolean tuned) {
            this.width = width;
            this.height = height;
            this.guiScale = guiScale;
            this.tuned = tuned;
        }

        public int guiWidth() {
            return (width + guiScale - 1) / guiScale;
        }

        public int guiHeight() {
            return (height + guiScale - 1) / guiScale;
        }
    }

    /** Escala automática de interface do Minecraft Java (opção "Automático", sem fonte Unicode forçada). */
    public static int vanillaGuiScale(int width, int height) {
        return Math.max(1, Math.min(width / 320, height / 240));
    }

    public static int normalizeMinGuiHeight(int value) {
        if (value < 240) return DEFAULT_MIN_GUI_HEIGHT;
        return Math.min(value, 480);
    }

    /**
     * @param viewWidth    largura real da área do jogo, em pixels
     * @param viewHeight   altura real da área do jogo, em pixels
     * @param maxScale     teto da escala (1.0 = resolução nativa da área)
     * @param minGuiHeight altura mínima da interface do Minecraft
     * @return a escolha, ou null se a área ainda não foi medida
     */
    public static Choice pick(int viewWidth, int viewHeight, double maxScale, int minGuiHeight) {
        if (viewWidth <= 0 || viewHeight <= 0) return null;
        if (!Double.isFinite(maxScale) || maxScale <= 0) maxScale = 1.0;
        int minGui = normalizeMinGuiHeight(minGuiHeight);
        int maxHeight = Math.max(1, (int) Math.min(Integer.MAX_VALUE, Math.round(viewHeight * maxScale)));
        Choice best = null;
        for (int g = 1; g <= MAX_GUI_SCALE; g++) {
            long low = Math.max(240L * g, (long) minGui * g);
            long high = Math.min(240L * (g + 1) - 1, maxHeight);
            if (low > high) continue;
            int height = (int) (high - high % g);
            if (height < low) continue;
            int width = roundToMultiple(viewWidth * (double) height / viewHeight, g);
            // Tela estreita (retrato): a largura limita a escala antes da altura; pula.
            if (vanillaGuiScale(width, height) != g) continue;
            best = new Choice(width, height, g, true);
        }
        if (best != null) return best;
        int width = Math.max(1, (int) Math.min(Integer.MAX_VALUE, Math.round(viewWidth * (double) maxHeight / viewHeight)));
        return new Choice(width, maxHeight, vanillaGuiScale(width, maxHeight), false);
    }

    private static int roundToMultiple(double value, int step) {
        long n = Math.round(value / step);
        return (int) Math.max(step, Math.min(Integer.MAX_VALUE - step, n * step));
    }
}
