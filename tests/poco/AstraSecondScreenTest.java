package com.tungsten.fcl.voice;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Segunda tela sem Android: página responde mesmo com conexões paradas, link errado é recusado, só rede local entra. */
public final class AstraSecondScreenTest {
    private static String get(int port, String path) throws Exception {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), 1000);
            s.setSoTimeout(3000);
            s.getOutputStream().write(("GET " + path + " HTTP/1.1\r\nHost: x\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            InputStream in = s.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("ok: " + what);
    }

    public static void main(String[] args) throws Exception {
        AstraSecondScreen ss = new AstraSecondScreen();
        List<AstraSecondScreen.Link> links = ss.startFor(Collections.singletonList(new String[]{"Wi-Fi", "127.0.0.1"}));
        check(links.size() == 1 && links.get(0).url.endsWith("/" + ss.code()), "link com o código");
        int port = ss.port();
        check(ss.selfTest("127.0.0.1"), "teste do próprio celular");
        List<Socket> idle = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            Socket s = new Socket();
            s.connect(new InetSocketAddress("127.0.0.1", port));
            idle.add(s);
        }
        long t = System.currentTimeMillis();
        String page = get(port, "/" + ss.code());
        check(page.startsWith("HTTP/1.1 200") && page.contains("RADAR"), "página abre");
        check(System.currentTimeMillis() - t < 1500, "página não espera conexões paradas");
        check(get(port, "/" + ss.code() + "/data").contains("\"age\":-1"), "sem dados do jogo ainda");
        check(ss.wanted() && ss.visitAge() >= 0, "página aberta é percebida");
        ss.update("{\"x\":1,\"e\":[]}");
        check(get(port, "/" + ss.code() + "/data?t=1").contains("\"d\":{\"x\":1"), "dados do jogo chegam");
        check(get(port, "/errado12").startsWith("HTTP/1.1 404"), "código errado recusado");
        check(!AstraSecondScreen.allowed(InetAddress.getByName("8.8.8.8")), "internet fora");
        check(AstraSecondScreen.allowed(InetAddress.getByName("192.168.43.20")), "roteador do celular dentro");
        check(AstraSecondScreen.allowed(InetAddress.getByName("10.0.0.7")), "rede 10.x dentro");
        for (Socket s : idle) s.close();
        ss.stop();
        check(!ss.running(), "desliga");
        boolean[][] qr = AstraQr.encode(links.get(0).url);
        check(qr != null && qr.length == 29, "QR do link (versão 3)");
        check(qr[0][0] && qr[0][6] && !qr[1][1] && qr[6][6] && qr[28][0] && qr[0][28], "padrões de canto do QR");
    }
}
