package com.astra.sentidos;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/** Fala com o Astra pela porta local da sessão, numa thread própria, sem travar o jogo. */
final class AstraLink {
    private static final String PORT = System.getenv("ASTRA_VOICE_PORT");
    private static final String TOKEN = System.getenv("ASTRA_VOICE_TOKEN");
    private static final BlockingQueue<String> QUEUE = new ArrayBlockingQueue<>(8);
    private static volatile boolean started;
    private static volatile int failures;
    /** O launcher diz se alguém está olhando a segunda tela; sem isso o mod quase não manda nada. */
    private static volatile boolean wanted;
    private static volatile boolean telemetryBusy;

    private AstraLink() {}

    static boolean available() {
        return PORT != null && !PORT.isEmpty() && TOKEN != null && !TOKEN.isEmpty() && PORT.matches("[0-9]{1,5}");
    }

    /** Pede uma vibração; descarta se a fila estiver cheia ou o launcher não responder. */
    static void haptic(String kind, float amount) {
        if (!available() || failures > 20) return;
        start();
        String json = "{\"token\":\"" + escape(TOKEN) + "\",\"op\":\"haptic\",\"kind\":\"" + kind
                + "\",\"amount\":" + Math.max(0f, Math.min(100f, amount)) + "}";
        QUEUE.offer(json);
    }

    static boolean telemetryWanted() {
        return wanted;
    }

    /** Envia o retrato do momento para a segunda tela; ignora se o anterior ainda não saiu. */
    static void telemetry(String data) {
        if (!available() || failures > 20 || telemetryBusy) return;
        start();
        String json = "{\"token\":\"" + escape(TOKEN) + "\",\"op\":\"telemetry\",\"data\":" + data + "}";
        if (QUEUE.offer(json)) telemetryBusy = true;
    }

    private static synchronized void start() {
        if (started) return;
        started = true;
        Thread t = new Thread(AstraLink::loop, "AstraSentidos-Link");
        t.setDaemon(true);
        t.start();
    }

    private static void loop() {
        int port = Integer.parseInt(PORT);
        while (true) {
            String json;
            try {
                json = QUEUE.take();
            } catch (InterruptedException e) {
                return;
            }
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress("127.0.0.1", port), 500);
                s.setSoTimeout(1000);
                byte[] body = json.getBytes(StandardCharsets.UTF_8);
                DataOutputStream out = new DataOutputStream(s.getOutputStream());
                out.writeInt(body.length);
                out.write(body);
                out.flush();
                DataInputStream in = new DataInputStream(s.getInputStream());
                int size = in.readInt();
                if (size < 0 || size > 4096) throw new java.io.IOException("resposta");
                byte[] reply = new byte[size];
                in.readFully(reply);
                if (json.contains("\"op\":\"telemetry\"")) wanted = new String(reply, StandardCharsets.UTF_8).contains("\"want\":true");
                failures = 0;
            } catch (Exception e) {
                failures++;
            } finally {
                if (json.contains("\"op\":\"telemetry\"")) telemetryBusy = false;
            }
        }
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
