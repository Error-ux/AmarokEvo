package deltazero.amarok.mpvex;

import android.util.Log;

import androidx.annotation.NonNull;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import deltazero.amarok.utils.AppExecutors;

/**
 * Lightweight localhost-only HTTP range proxy allowing libmpv to seek and stream smoothly from
 * authenticated SMB2/3, FTP, and WebDAV shares without exposing credentials in player logs.
 */
public final class LocalStreamProxy {
    private static final String TAG = "LocalStreamProxy";

    public interface StreamSource {
        long getContentLength();
        String getMimeType();
        InputStream openStream(long byteOffset) throws IOException;
    }

    private static final LocalStreamProxy INSTANCE = new LocalStreamProxy();
    private final Map<String, StreamSource> routes = new ConcurrentHashMap<>();
    private ServerSocket serverSocket;
    private volatile boolean running = false;
    private int port = -1;

    private LocalStreamProxy() {}

    public static LocalStreamProxy getInstance() {
        return INSTANCE;
    }

    public synchronized String registerSource(@NonNull StreamSource source) throws IOException {
        ensureStarted();
        String token = UUID.randomUUID().toString();
        routes.put(token, source);
        return String.format(Locale.US, "http://127.0.0.1:%d/%s", port, token);
    }

    private synchronized void ensureStarted() throws IOException {
        if (running && serverSocket != null && !serverSocket.isClosed()) return;
        serverSocket = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
        port = serverSocket.getLocalPort();
        running = true;
        AppExecutors.io().execute(this::acceptLoop);
    }

    private void acceptLoop() {
        while (running && serverSocket != null && !serverSocket.isClosed()) {
            try {
                Socket client = serverSocket.accept();
                AppExecutors.io().execute(() -> handleClient(client));
            } catch (IOException e) {
                if (running) Log.w(TAG, "Proxy accept error", e);
                break;
            }
        }
    }

    private void handleClient(Socket socket) {
        try (Socket s = socket;
             BufferedReader reader = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII));
             OutputStream out = s.getOutputStream()) {

            String requestLine = reader.readLine();
            if (requestLine == null) return;
            String[] parts = requestLine.split(" ");
            if (parts.length < 2) return;

            String token = parts[1].startsWith("/") ? parts[1].substring(1) : parts[1];
            long rangeStart = 0;
            boolean hasRange = false;

            String header;
            while ((header = reader.readLine()) != null && !header.isEmpty()) {
                if (header.toLowerCase(Locale.ROOT).startsWith("range: bytes=")) {
                    String spec = header.substring("range: bytes=".length()).trim();
                    int dash = spec.indexOf('-');
                    if (dash > 0) {
                        try {
                            rangeStart = Long.parseLong(spec.substring(0, dash));
                            hasRange = true;
                        } catch (NumberFormatException ignored) {}
                    }
                }
            }

            StreamSource source = routes.get(token);
            if (source == null) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                return;
            }

            long total = source.getContentLength();
            String mime = source.getMimeType() != null ? source.getMimeType() : "application/octet-stream";

            try (InputStream in = source.openStream(rangeStart)) {
                StringBuilder resp = new StringBuilder();
                if (hasRange && total > 0 && rangeStart < total) {
                    long len = total - rangeStart;
                    resp.append("HTTP/1.1 206 Partial Content\r\n");
                    resp.append("Content-Range: bytes ").append(rangeStart).append("-")
                            .append(total - 1).append("/").append(total).append("\r\n");
                    resp.append("Content-Length: ").append(len).append("\r\n");
                } else {
                    resp.append("HTTP/1.1 200 OK\r\n");
                    if (total > 0) {
                        resp.append("Content-Length: ").append(total).append("\r\n");
                    }
                }
                resp.append("Accept-Ranges: bytes\r\n");
                resp.append("Content-Type: ").append(mime).append("\r\n");
                resp.append("Connection: close\r\n\r\n");
                out.write(resp.toString().getBytes(StandardCharsets.US_ASCII));

                byte[] buf = new byte[64 * 1024];
                int read;
                while ((read = in.read(buf)) != -1) {
                    out.write(buf, 0, read);
                }
                out.flush();
            }
        } catch (IOException ignored) {
            // Client disconnected during seek/close — normal for media streaming
        }
    }
}
