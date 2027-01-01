package com.tungsten.fcl.voice;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Segunda tela: uma página no Wi-Fi local com um radar (posição, vida, monstros e jogadores por perto),
 * alimentada pelo mod Astra Sentidos. Só existe enquanto a pessoa deixa ligada; o endereço leva um código aleatório.
 */
public final class AstraSecondScreen {
    private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
    /** Porta fixa preferida, para o link ser fácil de digitar; se estiver ocupada, usa qualquer uma livre. */
    static final int PREFERRED_PORT = 47800;
    private final String code;
    private volatile ServerSocket server;
    private volatile String latest = "{}";
    private volatile long latestAt;
    private volatile long viewedAt;
    private volatile long servedAt;
    private volatile String lastVisitor = "";
    private ExecutorService workers;

    /** Um endereço deste celular numa rede local, com o nome da rede para mostrar na tela. */
    public static final class Link {
        public final String label, ip, url;

        Link(String label, String ip, String url) {
            this.label = label;
            this.ip = ip;
            this.url = url;
        }
    }

    public AstraSecondScreen() {
        SecureRandom random = new SecureRandom();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 8; i++) b.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        code = b.toString();
    }

    public String code() {
        return code;
    }

    public synchronized boolean running() {
        return server != null && !server.isClosed();
    }

    public int port() {
        ServerSocket s = server;
        return s == null ? -1 : s.getLocalPort();
    }

    /**
     * Liga o servidor em todas as redes do celular (Wi-Fi, roteador do celular, cabo USB) e devolve os links.
     * Lista vazia: nenhuma rede local (só dados móveis ou nada).
     * Antes, o servidor ficava preso ao endereço do Wi-Fi da hora em que era ligado; se o celular trocasse de
     * rede ou estivesse como roteador com outro nome de interface, o link mostrado não respondia.
     */
    public synchronized List<Link> start() throws Exception {
        return startFor(localAddresses());
    }

    synchronized List<Link> startFor(List<String[]> nets) throws Exception {
        if (nets.isEmpty()) return new ArrayList<>();
        if (!running()) {
            ServerSocket s = new ServerSocket();
            s.setReuseAddress(true);
            try {
                s.bind(new InetSocketAddress(PREFERRED_PORT), 16);
            } catch (Exception busy) {
                s.close();
                s = new ServerSocket();
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(0), 16);
            }
            server = s;
            // Navegadores abrem conexões extras sem mandar nada; com 3 atendentes fixos a página travava.
            // Cada conexão ganha a sua linha de execução (até 32), para uma conexão parada não segurar as outras.
            workers = new ThreadPoolExecutor(0, 32, 30, TimeUnit.SECONDS, new SynchronousQueue<>(), r -> {
                Thread t = new Thread(r, "AstraSecondScreen");
                t.setDaemon(true);
                return t;
            });
            final ServerSocket listening = s;
            Thread accept = new Thread(() -> serve(listening), "AstraSecondScreen-Accept");
            accept.setDaemon(true);
            accept.start();
        }
        return links(nets, server.getLocalPort());
    }

    /** Os links de agora (as redes podem mudar com o servidor ligado). */
    public synchronized List<Link> links() {
        if (!running()) return new ArrayList<>();
        return links(localAddresses(), server.getLocalPort());
    }

    private List<Link> links(List<String[]> nets, int port) {
        List<Link> result = new ArrayList<>();
        for (String[] n : nets) result.add(new Link(n[0], n[1], "http://" + n[1] + ":" + port + "/" + code));
        return result;
    }

    public synchronized void stop() {
        try {
            if (server != null) server.close();
        } catch (Exception ignored) {
        }
        server = null;
        if (workers != null) workers.shutdownNow();
        workers = null;
    }

    /** Dados novos do mod. */
    public void update(String json) {
        if (json == null || json.length() > 16000) return;
        latest = json;
        latestAt = System.currentTimeMillis();
    }

    /** O mod pergunta se vale mandar dados: só se a página foi aberta nos últimos 5 s. */
    public boolean wanted() {
        return running() && System.currentTimeMillis() - viewedAt < 5000;
    }

    /** Há quantos ms chegou o último dado do jogo, ou -1 se nunca chegou. */
    public long dataAge() {
        return latestAt == 0 ? -1 : System.currentTimeMillis() - latestAt;
    }

    /** Há quantos ms outro aparelho abriu a página ou pediu dados, ou -1 se ninguém abriu. */
    public long visitAge() {
        return servedAt == 0 ? -1 : System.currentTimeMillis() - servedAt;
    }

    public String lastVisitor() {
        return lastVisitor;
    }

    /**
     * Confere, deste celular, se o servidor responde no endereço da rede (não no 127.0.0.1).
     * Roda fora da tela (faz rede). true = a página está no ar nesse endereço.
     */
    public boolean selfTest(String ip) {
        int port = port();
        if (port <= 0) return false;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(ip, port), 1500);
            s.setSoTimeout(2000);
            OutputStream out = s.getOutputStream();
            out.write(("GET /" + code + "/ping HTTP/1.1\r\nHost: " + ip + "\r\nX-Astra-Self: 1\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII));
            String status = in.readLine();
            return status != null && status.startsWith("HTTP/1.1 200");
        } catch (Exception e) {
            return false;
        }
    }

    private void serve(ServerSocket s) {
        while (!s.isClosed()) {
            try {
                Socket c = s.accept();
                ExecutorService w = workers;
                if (w == null || !allowed(c.getInetAddress())) {
                    c.close();
                    continue;
                }
                try {
                    w.execute(() -> handle(c));
                } catch (Exception full) {
                    c.close();
                }
            } catch (Exception e) {
                if (s.isClosed()) return;
            }
        }
    }

    /** Só atende aparelhos da rede local; a rede móvel da operadora fica de fora. */
    static boolean allowed(InetAddress a) {
        if (a == null) return false;
        if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress()) return true;
        byte[] b = a.getAddress();
        if (b.length == 16) {
            boolean mapped = true;
            for (int i = 0; i < 10; i++) mapped &= b[i] == 0;
            mapped &= (b[10] & 0xFF) == 0xFF && (b[11] & 0xFF) == 0xFF;
            if (mapped) {
                try {
                    return allowed(InetAddress.getByAddress(new byte[]{b[12], b[13], b[14], b[15]}));
                } catch (Exception e) {
                    return false;
                }
            }
            return (b[0] & 0xFE) == 0xFC; // fc00::/7, rede local IPv6
        }
        return false;
    }

    private void handle(Socket c) {
        try (Socket socket = c) {
            socket.setSoTimeout(2500);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII), 2048);
            String line = in.readLine();
            if (line == null || line.length() > 300) return;
            boolean self = false;
            for (int i = 0; i < 60; i++) {
                String h = in.readLine();
                if (h == null || h.isEmpty()) break;
                if (h.regionMatches(true, 0, "X-Astra-Self:", 0, 13)) self = true;
            }
            String[] parts = line.split(" ");
            boolean get = parts.length >= 2 && ("GET".equals(parts[0]) || "HEAD".equals(parts[0]));
            String path = get ? parts[1] : "";
            int q = path.indexOf('?');
            if (q >= 0) path = path.substring(0, q);
            OutputStream out = socket.getOutputStream();
            boolean head = "HEAD".equals(parts[0]);
            if (path.equals("/" + code) || path.equals("/" + code + "/")) {
                if (!self) visited(socket);
                respond(out, 200, "text/html; charset=utf-8", PAGE, head);
            } else if (path.equals("/" + code + "/data")) {
                if (!self) {
                    viewedAt = System.currentTimeMillis();
                    visited(socket);
                }
                long age = dataAge();
                respond(out, 200, "application/json", "{\"age\":" + age + ",\"d\":" + latest + "}", head);
            } else if (path.equals("/" + code + "/ping")) {
                respond(out, 200, "text/plain; charset=utf-8", "ok", head);
            } else if (path.equals("/favicon.ico")) {
                respond(out, 404, "text/plain; charset=utf-8", "", head);
            } else {
                respond(out, 404, "text/html; charset=utf-8", WRONG, head);
            }
        } catch (Exception ignored) {
        }
    }

    private void visited(Socket socket) {
        servedAt = System.currentTimeMillis();
        InetAddress a = socket.getInetAddress();
        lastVisitor = a == null ? "" : a.getHostAddress();
    }

    private static void respond(OutputStream out, int status, String type, String body, boolean head) throws Exception {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        String headers = "HTTP/1.1 " + status + (status == 200 ? " OK" : " Not Found") + "\r\nContent-Type: " + type
                + "\r\nContent-Length: " + b.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n"
                + "X-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n\r\n";
        out.write(headers.getBytes(StandardCharsets.US_ASCII));
        if (!head) out.write(b);
        out.flush();
    }

    /** Endereços IPv4 das redes locais (Wi-Fi, roteador do celular, USB), sem rede móvel nem VPN. {nome, ip}. */
    static List<String[]> localAddresses() {
        List<String[]> wifi = new ArrayList<>(), other = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName().toLowerCase(java.util.Locale.ROOT);
                if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("tun") || name.startsWith("dummy")
                        || name.startsWith("ppp") || name.startsWith("v4-") || name.startsWith("ipsec")) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    String ip = a.getHostAddress();
                    if (name.startsWith("wlan0")) wifi.add(0, new String[]{"Wi-Fi", ip});
                    else if (name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap"))
                        wifi.add(new String[]{"Roteador deste celular", ip});
                    else if (name.startsWith("rndis") || name.startsWith("usb") || name.startsWith("ncm"))
                        other.add(new String[]{"Cabo USB", ip});
                    else other.add(new String[]{"Rede " + ni.getName(), ip});
                }
            }
        } catch (Exception ignored) {
        }
        wifi.addAll(other);
        return wifi;
    }

    static final String WRONG = "<!DOCTYPE html><html lang=pt-BR><head><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>"
            + "<title>Astra</title></head><body style='background:#120c22;color:#fff;font-family:system-ui,sans-serif;padding:24px'>"
            + "<h2 style='color:#a855f7'>Link antigo ou incompleto</h2><p>O código muda a cada jogo. No celular do jogo, abra a engrenagem ⚙ &gt; "
            + "Segunda tela e leia o QR code de novo.</p></body></html>";

    static final String PAGE = "<!DOCTYPE html><html lang=pt-BR><head><meta charset=utf-8>"
            + "<meta name=viewport content='width=device-width,initial-scale=1'><title>Astra • Segunda tela</title>"
            + "<style>body{margin:0;background:#120c22;color:#fff;font-family:system-ui,sans-serif;display:flex;flex-direction:column;align-items:center}"
            + "h1{font-size:14px;letter-spacing:.15em;color:#a855f7;margin:14px 0 4px}#info{font-size:15px;margin:4px 0;color:#c4b5fd;text-align:center}"
            + "#hp{width:min(90vw,420px);height:12px;background:#2a1f45;border-radius:6px;overflow:hidden;margin:6px 0}#hpb{height:100%;background:#ef4444;width:0}"
            + "canvas{width:min(94vw,94vh - 120px);max-width:520px;aspect-ratio:1;border:2px solid #7c3aed;border-radius:50%;background:#160f26}"
            + "#leg{font-size:13px;color:#c4b5fd;margin:8px}#st{font-size:13px;color:#fbbf24;min-height:18px}</style></head><body>"
            + "<h1>◆ ASTRA • RADAR</h1><div id=info>Esperando o jogo…</div><div id=hp><div id=hpb></div></div><canvas id=c width=520 height=520></canvas>"
            + "<div id=leg><b style='color:#f87171'>●</b> monstro &nbsp; <b style='color:#60a5fa'>●</b> jogador &nbsp; <b style='color:#4ade80'>●</b> outro &nbsp; anéis de 8 blocos</div><div id=st></div>"
            + "<script>const c=document.getElementById('c'),g=c.getContext('2d'),R=24;"
            + "function dir(y){const d=['Sul','Sudoeste','Oeste','Noroeste','Norte','Nordeste','Leste','Sudeste'];return d[Math.round((((y%360)+360)%360)/45)%8]}"
            + "function draw(d){const W=c.width,cx=W/2,s=(W/2-14)/R;g.clearRect(0,0,W,W);g.strokeStyle='#3b2a63';g.lineWidth=2;"
            + "for(const r of [8,16,24]){g.beginPath();g.arc(cx,cx,r*s,0,7);g.stroke()}"
            + "const a=d.yaw*Math.PI/180,ca=Math.cos(a),sa=Math.sin(a);"
            + "for(const e of d.e||[]){const fx=-sa,fz=ca;const f=e[0]*fx+e[1]*fz,r=e[0]*ca+e[1]*sa;"
            + "const x=cx-r*s,y=cx-f*s;g.fillStyle=e[2]=='m'?'#f87171':e[2]=='p'?'#60a5fa':'#4ade80';g.beginPath();g.arc(x,y,e[2]=='a'?5:8,0,7);g.fill()}"
            + "g.fillStyle='#fff';g.beginPath();g.moveTo(cx,cx-14);g.lineTo(cx-9,cx+10);g.lineTo(cx+9,cx+10);g.closePath();g.fill()}"
            + "async function tick(){try{const r=await fetch(location.pathname.replace(/\\/$/,'')+'/data',{cache:'no-store'});const j=await r.json();const d=j.d;"
            + "if(d&&d.x!==undefined){document.getElementById('info').textContent='X '+d.x+'  Y '+d.y+'  Z '+d.z+'  •  olhando para o '+dir(d.yaw)+'  •  vida '+d.hp+'/'+d.max;"
            + "document.getElementById('hpb').style.width=Math.max(0,Math.min(100,d.hp/d.max*100))+'%';draw(d)}"
            + "document.getElementById('st').textContent=j.age<0?'Página conectada, mas o jogo ainda não mandou dados. Veja no celular do jogo: engrenagem ⚙ > Segunda tela.':j.age>3000?'Sem dados novos do jogo.':''}"
            + "catch(e){document.getElementById('st').textContent='Sem conexão com o celular do jogo. Os dois precisam estar na mesma rede e a segunda tela ligada.'}setTimeout(tick,500)}tick()</script></body></html>";
}
