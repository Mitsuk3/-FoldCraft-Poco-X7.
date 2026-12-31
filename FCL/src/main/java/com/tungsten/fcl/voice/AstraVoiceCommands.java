package com.tungsten.fcl.voice;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Comandos de voz em português: a frase reconhecida no próprio celular vira o toque de uma tecla do jogo.
 * As teclas vêm do options.txt da instalação, então seguem o que você configurou no jogo e nos mods.
 */
public final class AstraVoiceCommands {
    /** Mesmos códigos do FCLInput para os botões do mouse. */
    static final int MOUSE_LEFT = 1000, MOUSE_MIDDLE = 1001, MOUSE_RIGHT = 1002;
    private static final String[] NUMBERS = {"um", "dois", "tres", "quatro", "cinco", "seis", "sete", "oito", "nove"};

    public static final class Command {
        public final String label;
        public final String keyName;
        public final int keycode;
        Command(String label, String keyName, int keycode) {
            this.label = label;
            this.keyName = keyName;
            this.keycode = keycode;
        }
    }

    private static final class Entry {
        final String label;
        final String[] phrases;
        final String option;      // id exato no options.txt, como key_key.inventory
        final String[] contains;  // ou parte do id, para teclas de mods (stand, habilidade)
        final String fallback;    // tecla padrão do Minecraft quando o options.txt não diz
        Entry(String label, String[] phrases, String option, String[] contains, String fallback) {
            this.label = label;
            this.phrases = phrases;
            this.option = option;
            this.contains = contains;
            this.fallback = fallback;
        }
    }

    private static final Entry[] ENTRIES = {
            new Entry("Abrir inventário", new String[]{"abrir inventario", "abre o inventario", "abre inventario", "inventario", "mochila"}, "key_key.inventory", null, "key.keyboard.e"),
            new Entry("Invocar Stand", new String[]{"invocar stand", "invoca o stand", "invoca stand", "chamar stand", "guardar stand", "stand"}, null, new String[]{"stand"}, null),
            new Entry("Usar habilidade", new String[]{"usar habilidade", "usa a habilidade", "habilidade", "poder"}, null, new String[]{"abilit", "habilidade"}, null),
            new Entry("Pular", new String[]{"pular", "pula"}, "key_key.jump", null, "key.keyboard.space"),
            new Entry("Agachar", new String[]{"agachar", "agacha"}, "key_key.sneak", null, "key.keyboard.left.shift"),
            new Entry("Soltar item", new String[]{"soltar item", "solta o item", "jogar item", "dropar"}, "key_key.drop", null, "key.keyboard.q"),
            new Entry("Trocar câmera", new String[]{"mudar camera", "trocar camera", "muda a camera", "terceira pessoa", "camera"}, "key_key.togglePerspective", null, "key.keyboard.f5"),
            new Entry("Abrir chat", new String[]{"abrir chat", "abre o chat", "chat"}, "key_key.chat", null, "key.keyboard.t"),
            new Entry("Trocar de mão", new String[]{"trocar de mao", "trocar mao", "outra mao"}, "key_key.swapHands", null, "key.keyboard.f"),
            new Entry("Pausar", new String[]{"pausar", "pausa", "menu"}, null, null, "key.keyboard.escape"),
    };

    private final Map<String, String> options = new HashMap<>();

    public AstraVoiceCommands(File gameDir) {
        if (gameDir == null) return;
        File file = new File(gameDir, "options.txt");
        if (!file.isFile() || file.length() > 2_000_000) return;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                int colon = line.indexOf(':');
                if (colon <= 0 || !line.startsWith("key_")) continue;
                options.put(line.substring(0, colon), line.substring(colon + 1).trim());
            }
        } catch (Exception ignored) {
        }
    }

    AstraVoiceCommands(Map<String, String> options) {
        this.options.putAll(options);
    }

    static String normalize(String text) {
        String n = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return n.replaceAll("[^a-z0-9 ]+", " ").replaceAll("\\s+", " ").trim();
    }

    /** O comando que a frase pede, ou null se ela não for um comando. */
    public Command match(String text) {
        if (text == null) return null;
        String t = " " + normalize(text) + " ";
        if (t.trim().isEmpty() || t.length() > 80) return null;
        Command slot = hotbar(t);
        if (slot != null) return slot;
        Entry best = null;
        String bestPhrase = "";
        for (Entry e : ENTRIES) {
            for (String p : e.phrases) {
                if (p.length() > bestPhrase.length() && t.contains(" " + p + " ")) {
                    best = e;
                    bestPhrase = p;
                }
            }
        }
        if (best == null) return null;
        String key = keyFor(best);
        int code = keycode(key);
        return code < 0 ? new Command(best.label, null, -1) : new Command(best.label, key, code);
    }

    private Command hotbar(String t) {
        String[] words = t.trim().split(" ");
        for (int i = 0; i + 1 < words.length; i++) {
            String w = words[i];
            if (!w.equals("item") && !w.equals("slot") && !w.equals("espaco") && !w.equals("hotbar")) continue;
            int n = number(words[i + 1]);
            if (n < 1) continue;
            String key = options.get("key_key.hotbar." + n);
            if (key == null) key = "key.keyboard." + n;
            int code = keycode(key);
            return new Command("Item " + n, key, code);
        }
        return null;
    }

    private static int number(String w) {
        if (w.matches("[1-9]")) return Integer.parseInt(w);
        for (int i = 0; i < NUMBERS.length; i++) if (NUMBERS[i].equals(w)) return i + 1;
        return -1;
    }

    private String keyFor(Entry e) {
        if (e.option != null) {
            String v = options.get(e.option);
            return v != null ? v : e.fallback;
        }
        if (e.contains != null) {
            String found = null;
            for (Map.Entry<String, String> o : options.entrySet()) {
                String id = o.getKey().toLowerCase(Locale.ROOT);
                for (String c : e.contains) {
                    if (!id.contains(c)) continue;
                    // Para o Stand, prefere a tecla de invocar/alternar à de outras ações.
                    if (found == null || id.contains("summon") || id.contains("toggle")) found = o.getValue();
                }
            }
            return found != null ? found : e.fallback;
        }
        return e.fallback;
    }

    /** Lista para a tela de ajuda: o que falar e que tecla vai. */
    public List<String> describe() {
        List<String> out = new ArrayList<>();
        for (Entry e : ENTRIES) {
            String key = keyFor(e);
            String shown = key == null || keycode(key) < 0 ? "sem tecla encontrada" : pretty(key);
            out.add("\"" + e.phrases[0] + "\" → " + e.label + " (" + shown + ")");
        }
        out.add("\"item 1\" a \"item 9\" → barra de itens");
        return out;
    }

    static String pretty(String key) {
        if (key.startsWith("key.keyboard.")) return key.substring(13).toUpperCase(Locale.ROOT);
        if (key.equals("key.mouse.left")) return "botão esquerdo";
        if (key.equals("key.mouse.right")) return "botão direito";
        if (key.equals("key.mouse.middle")) return "botão do meio";
        return key;
    }

    private static final Map<String, Integer> KEYS = new LinkedHashMap<>();
    static {
        String row1 = "qwertyuiop", row2 = "asdfghjkl", row3 = "zxcvbnm";
        for (int i = 0; i < row1.length(); i++) KEYS.put(String.valueOf(row1.charAt(i)), 16 + i);
        for (int i = 0; i < row2.length(); i++) KEYS.put(String.valueOf(row2.charAt(i)), 30 + i);
        for (int i = 0; i < row3.length(); i++) KEYS.put(String.valueOf(row3.charAt(i)), 44 + i);
        for (int i = 1; i <= 9; i++) KEYS.put(String.valueOf(i), 1 + i);
        KEYS.put("0", 11);
        for (int i = 1; i <= 10; i++) KEYS.put("f" + i, 58 + i);
        KEYS.put("f11", 87);
        KEYS.put("f12", 88);
        KEYS.put("escape", 1);
        KEYS.put("tab", 15);
        KEYS.put("space", 57);
        KEYS.put("enter", 28);
        KEYS.put("backspace", 14);
        KEYS.put("left.shift", 42);
        KEYS.put("right.shift", 54);
        KEYS.put("left.control", 29);
        KEYS.put("right.control", 97);
        KEYS.put("left.alt", 56);
        KEYS.put("right.alt", 100);
        KEYS.put("grave.accent", 41);
        KEYS.put("minus", 12);
        KEYS.put("equal", 13);
        KEYS.put("caps.lock", 58);
        KEYS.put("up", 103);
        KEYS.put("down", 108);
        KEYS.put("left", 105);
        KEYS.put("right", 106);
    }

    /** Código de tecla do FCL (Linux evdev) para o nome de tecla do Minecraft; -1 se não souber. */
    static int keycode(String key) {
        if (key == null) return -1;
        if (key.equals("key.mouse.left")) return MOUSE_LEFT;
        if (key.equals("key.mouse.right")) return MOUSE_RIGHT;
        if (key.equals("key.mouse.middle")) return MOUSE_MIDDLE;
        if (!key.startsWith("key.keyboard.")) return -1;
        Integer code = KEYS.get(key.substring(13));
        return code == null ? -1 : code;
    }
}
