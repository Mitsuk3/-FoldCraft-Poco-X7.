import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** Example Java 8 transport; call from a worker, never the Minecraft render thread. */
public final class AstraVoiceClient {
    private AstraVoiceClient() {}

    public static boolean available() {
        return System.getenv("ASTRA_VOICE_PORT") != null
            && !System.getenv("ASTRA_VOICE_PORT").isEmpty()
            && System.getenv("ASTRA_VOICE_TOKEN") != null
            && !System.getenv("ASTRA_VOICE_TOKEN").isEmpty();
    }

    /** Pass a trusted JSON object built by your JSON library, without a token property. */
    public static String call(String json) throws IOException {
        if (!available()) throw new IOException("Astra Voice unavailable");
        String token = System.getenv("ASTRA_VOICE_TOKEN");
        if (!token.matches("[A-Za-z0-9_=-]{32,64}")) throw new IOException("Invalid session token");
        int port;
        try { port = Integer.parseInt(System.getenv("ASTRA_VOICE_PORT")); }
        catch (NumberFormatException ex) { throw new IOException("Invalid port", ex); }
        if (port < 1 || port > 65535) throw new IOException("Invalid port");
        String object = json.trim();
        if (!object.startsWith("{") || !object.endsWith("}")) throw new IOException("JSON object expected");
        String fields = object.substring(1, object.length() - 1).trim();
        String request = "{\"token\":\"" + token + "\"" + (fields.isEmpty() ? "" : "," + fields) + "}";
        byte[] bytes = request.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 1 || bytes.length > 16384) throw new IOException("Request too large");
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), 1000);
            s.setSoTimeout(7000);
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            out.writeInt(bytes.length);
            out.write(bytes);
            out.flush();
            DataInputStream in = new DataInputStream(s.getInputStream());
            int size = in.readInt();
            if (size < 1 || size > 3000000) throw new IOException("Invalid response size");
            byte[] response = new byte[size];
            in.readFully(response);
            return new String(response, StandardCharsets.UTF_8);
        }
    }
}
