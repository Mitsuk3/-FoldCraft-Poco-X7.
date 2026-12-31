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
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Segunda tela: uma página no Wi-Fi local com um radar (posição, vida, monstros e jogadores por perto),
 * alimentada pelo mod Astra Sentidos. Só existe enquanto a pessoa deixa ligada; o endereço leva um código aleatório.
 */
public final class AstraSecondScreen {
    private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
    private final String code;
    private volatile ServerSocket server;
    private volatile String latest = "{}";
    private volatile long latestAt;
    private volatile long viewedAt;
    private ExecutorService workers;

    public AstraSecondScreen() {
        SecureRandom random = new SecureRandom();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 8; i++) b.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        code = b.toString();
    }

    public synchronized boolean running() {
        return server != null && !server.isClosed();
    }

    /** Liga o servidor e devolve o endereço para abrir no outro celular, ou null se não houver Wi-Fi. */
    public synchronized String start() throws Exception {
        return startOn(localAddress());
    }

    synchronized String startOn(String ip) throws Exception {
        if (ip == null) return null;
        if (!running()) {
            ServerSocket s = new ServerSocket();
            s.setReuseAddress(true);
            s.bind(new InetSocketAddress(InetAddress.getByName(ip), 0), 8);
            server = s;
            workers = Executors.newFixedThreadPool(3, r -> {
                Thread t = new Thread(r, "AstraSecondScreen");
                t.setDaemon(true);
                return t;
            });
            Thread accept = new Thread(() -> serve(s), "AstraSecondScreen-Accept");
            accept.setDaemon(true);
            accept.start();
        }
        return "http://" + ip + ":" + server.getLocalPort() + "/" + code;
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

    private void serve(ServerSocket s) {
        while (!s.isClosed()) {
            try {
                Socket c = s.accept();
                ExecutorService w = workers;
                if (w == null) {
                    c.close();
                    continue;
                }
                w.execute(() -> handle(c));
            } catch (Exception e) {
                if (s.isClosed()) return;
            }
        }
    }

    private void handle(Socket c) {
        try (Socket socket = c) {
            socket.setSoTimeout(4000);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII), 2048);
            String line = in.readLine();
            if (line == null || line.length() > 300) return;
            for (int i = 0; i < 40; i++) {
                String h = in.readLine();
                if (h == null || h.isEmpty()) break;
            }
            String[] parts = line.split(" ");
            String path = parts.length >= 2 && "GET".equals(parts[0]) ? parts[1] : "";
            OutputStream out = socket.getOutputStream();
            if (path.equals("/" + code) || path.equals("/" + code + "/")) {
                respond(out, 200, "text/html; charset=utf-8", PAGE);
            } else if (path.equals("/" + code + "/data")) {
                viewedAt = System.currentTimeMillis();
                long age = latestAt == 0 ? -1 : System.currentTimeMillis() - latestAt;
                respond(out, 200, "application/json", "{\"age\":" + age + ",\"d\":" + latest + "}");
            } else {
                respond(out, 404, "text/plain; charset=utf-8", "Endereço inválido.");
            }
        } catch (Exception ignored) {
        }
    }

    private static void respond(OutputStream out, int status, String type, String body) throws Exception {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + status + (status == 200 ? " OK" : " Not Found") + "\r\nContent-Type: " + type
                + "\r\nContent-Length: " + b.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n"
                + "X-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.US_ASCII));
        out.write(b);
        out.flush();
    }

    /** Endereço IPv4 da rede local (Wi-Fi ou ponto de acesso), sem rede móvel. */
    static String localAddress() {
        try {
            String fallback = null;
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName().toLowerCase(java.util.Locale.ROOT);
                if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("tun")) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    if (name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan")) return a.getHostAddress();
                    if (fallback == null) fallback = a.getHostAddress();
                }
            }
            return fallback;
        } catch (Exception e) {
            return null;
        }
    }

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
            + "document.getElementById('st').textContent=j.age<0?'O jogo ainda não mandou dados. Confira se o Astra Sentidos 1.1 está instalado.':j.age>3000?'Sem dados novos do jogo.':''}"
            + "catch(e){document.getElementById('st').textContent='Sem conexão com o celular do jogo.'}setTimeout(tick,500)}tick()</script></body></html>";
}
