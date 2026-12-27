package com.renzo.without.capture;

import android.net.VpnService;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Local, explicit HTTP proxy for apps which honor the VPN network's ProxyInfo.
 * HTTP requests are inspected before forwarding; HTTPS CONNECT is passed through
 * unchanged and only its visible ClientHello SNI is observed.
 */
final class LocalProxyBridge implements Closeable {
    static final int PORT = 8888;
    private static final int MAX_HEADER_BYTES = 32 * 1024;
    private static final int MAX_CAPTURE_BODY_BYTES = 512 * 1024;
    private static final int MAX_TLS_RECORD_BYTES = 18_432;

    interface Events {
        void onConnection(String host, String protocol);
        void onHttpRequest(String host, String query, String body, String userAgent);
        void onError(String message);
    }

    private final VpnService vpn;
    private final String targetPackage;
    private final Events events;
    private final ExecutorService workers = Executors.newCachedThreadPool();
    private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();
    private volatile boolean running;
    private ServerSocket server;
    private Thread acceptThread;

    LocalProxyBridge(VpnService vpn, String targetPackage, Events events) {
        this.vpn = vpn;
        this.targetPackage = targetPackage;
        this.events = events;
    }

    void start() throws IOException {
        ServerSocket listening = new ServerSocket();
        listening.setReuseAddress(true);
        listening.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 32);
        server = listening;
        running = true;
        acceptThread = new Thread(() -> {
            while (running) {
                try {
                    Socket client = server.accept();
                    client.setSoTimeout(15_000);
                    sockets.add(client);
                    workers.execute(() -> handle(client));
                } catch (IOException e) {
                    if (running) report("Local proxy accept failed: " + safeMessage(e));
                }
            }
        }, "Renzo-Proxy-Accept");
        acceptThread.start();
    }

    private void handle(Socket client) {
        Socket upstream = null;
        try {
            PushbackInputStream clientInput =
                    new PushbackInputStream(client.getInputStream(), MAX_TLS_RECORD_BYTES + 5);
            OutputStream clientOutput = client.getOutputStream();
            byte[] headerBytes = readHeader(clientInput);
            if (headerBytes == null) return;

            String headerText = new String(headerBytes, StandardCharsets.ISO_8859_1);
            String[] lines = headerText.split("\\r\\n");
            if (lines.length == 0) {
                sendError(clientOutput, 400, "Bad Request");
                return;
            }

            String[] request = lines[0].split(" ", 3);
            if (request.length < 2) {
                sendError(clientOutput, 400, "Bad Request");
                return;
            }
            String method = request[0].toUpperCase(Locale.ROOT);
            String destination = request[1];

            if ("CONNECT".equals(method)) {
                Authority authority = parseAuthority(destination, 443);
                if (authority == null) {
                    sendError(clientOutput, 400, "Invalid CONNECT target");
                    return;
                }
                upstream = openProtected(authority.host, authority.port);
                OutputStream upstreamOutput = upstream.getOutputStream();
                InputStream upstreamInput = upstream.getInputStream();

                writeAscii(clientOutput,
                        "HTTP/1.1 200 Connection Established\r\nProxy-Agent: RENZO-PRIME\r\n\r\n");
                clientOutput.flush();

                byte[] hello = readInitialTlsRecord(clientInput);
                String sni = TlsSniParser.extractServerName(hello);
                String observedHost = sni == null ? authority.host : sni;
                events.onConnection(observedHost, sni == null ? "TLS CONNECT" : "TLS SNI");
                if (hello != null) {
                    upstreamOutput.write(hello);
                    upstreamOutput.flush();
                }
                client.setSoTimeout(0);
                upstream.setSoTimeout(0);
                relay(client, clientInput, clientOutput, upstream, upstreamInput, upstreamOutput);
                return;
            }

            HttpRequest http = parseHttpRequest(lines, request, destination);
            if (http == null) {
                sendError(clientOutput, 400, "Host header required");
                return;
            }
            boolean expectContinue = hasHeader(lines, "expect", "100-continue");
            if (expectContinue) writeAscii(clientOutput, "HTTP/1.1 100 Continue\r\n\r\n");

            byte[] inspectedBody = null;
            if (http.contentLength >= 0 && http.contentLength <= MAX_CAPTURE_BODY_BYTES) {
                inspectedBody = readExactly(clientInput, (int) http.contentLength);
                if (inspectedBody == null) {
                    sendError(clientOutput, 400, "Incomplete request body");
                    return;
                }
            }

            upstream = openProtected(http.host, http.port);
            OutputStream upstreamOutput = upstream.getOutputStream();
            InputStream upstreamInput = upstream.getInputStream();

            StringBuilder forwarded = new StringBuilder();
            forwarded.append(http.method).append(' ').append(http.path).append(' ')
                    .append(http.version).append("\r\n");
            boolean hasConnection = false;
            boolean hasHost = false;
            for (int i = 1; i < lines.length; i++) {
                String line = lines[i];
                int colon = line.indexOf(':');
                if (colon <= 0) continue;
                String name = line.substring(0, colon).trim();
                String lower = name.toLowerCase(Locale.ROOT);
                if ("proxy-connection".equals(lower) || "proxy-authorization".equals(lower)) continue;
                if ("connection".equals(lower)) {
                    forwarded.append("Connection: close\r\n");
                    hasConnection = true;
                } else {
                    forwarded.append(line).append("\r\n");
                }
                if ("host".equals(lower)) hasHost = true;
            }
            if (!hasHost) forwarded.append("Host: ").append(http.authority).append("\r\n");
            if (!hasConnection) forwarded.append("Connection: close\r\n");
            forwarded.append("\r\n");

            events.onConnection(http.host, "HTTP");
            String bodyText = inspectedBody == null ? "" :
                    new String(inspectedBody, StandardCharsets.UTF_8);
            events.onHttpRequest(http.host, http.query, bodyText, http.userAgent);

            writeAscii(upstreamOutput, forwarded.toString());
            if (inspectedBody != null && inspectedBody.length > 0) {
                upstreamOutput.write(inspectedBody);
                upstreamOutput.flush();
            }
            client.setSoTimeout(0);
            upstream.setSoTimeout(0);
            relay(client, clientInput, clientOutput, upstream, upstreamInput, upstreamOutput);
        } catch (Exception e) {
            if (running) report("Proxy connection ended: " + safeMessage(e));
            if (upstream != null) closeQuietly(upstream);
            closeQuietly(client);
        } finally {
            sockets.remove(client);
            if (upstream != null) sockets.remove(upstream);
            closeQuietly(client);
            if (upstream != null) closeQuietly(upstream);
        }
    }

    private HttpRequest parseHttpRequest(String[] lines, String[] request, String destination)
            throws Exception {
        String hostHeader = headerValue(lines, "host");
        URI uri = null;
        if (destination.startsWith("http://")) uri = new URI(destination);

        String host = uri != null ? uri.getHost() : null;
        int port = uri != null && uri.getPort() >= 0 ? uri.getPort() : 80;
        String path = uri == null ? destination : rawPathAndQuery(uri);
        String authority = host;

        if (hostHeader != null) {
            Authority parsed = parseAuthority(hostHeader.trim(), 80);
            if (parsed != null) {
                if (host == null) host = parsed.host;
                if (uri == null && parsed.port != 80) port = parsed.port;
                if (authority == null) authority = hostHeader.trim();
            }
        }
        if (host == null || host.trim().isEmpty()) return null;
        if (authority == null) authority = host + (port == 80 ? "" : ":" + port);

        String query = "";
        try {
            URI pathUri = new URI(path);
            if (pathUri.getRawQuery() != null) query = pathUri.getRawQuery();
        } catch (Exception ignored) { }

        long contentLength = -1;
        String length = headerValue(lines, "content-length");
        if (length != null) {
            try {
                contentLength = Long.parseLong(length.trim());
                if (contentLength < 0) contentLength = -1;
            } catch (NumberFormatException ignored) { }
        }
        String transferEncoding = headerValue(lines, "transfer-encoding");
        if (transferEncoding != null
                && transferEncoding.toLowerCase(Locale.ROOT).contains("chunked")) {
            contentLength = -1;
        }

        HttpRequest result = new HttpRequest();
        result.method = request[0];
        result.version = request.length > 2 ? request[2] : "HTTP/1.1";
        result.path = path == null || path.isEmpty() ? "/" : path;
        result.host = host;
        result.port = port;
        result.authority = authority;
        result.query = query;
        result.userAgent = headerValue(lines, "user-agent");
        result.contentLength = contentLength;
        return result;
    }

    private Socket openProtected(String host, int port) throws IOException {
        Socket socket = new Socket();
        if (!vpn.protect(socket)) {
            closeQuietly(socket);
            throw new IOException("Could not protect upstream socket from VPN routing");
        }
        socket.connect(new InetSocketAddress(host, port), 12_000);
        socket.setSoTimeout(30_000);
        sockets.add(socket);
        return socket;
    }

    private static void relay(Socket client, InputStream clientInput, OutputStream clientOutput,
                              Socket upstream, InputStream upstreamInput, OutputStream upstreamOutput)
            throws IOException, InterruptedException {
        Thread clientToServer = new Thread(() -> {
            try {
                copy(clientInput, upstreamOutput);
                try { upstream.shutdownOutput(); } catch (IOException ignored) { }
            } catch (IOException ignored) {
                try { upstream.shutdownOutput(); } catch (IOException ignoredAgain) { }
            }
        }, "Renzo-Proxy-Upstream");
        Thread serverToClient = new Thread(() -> {
            try {
                copy(upstreamInput, clientOutput);
                clientOutput.flush();
            } catch (IOException ignored) {
            } finally {
                closeQuietly(upstream);
                closeQuietly(client);
            }
        }, "Renzo-Proxy-Downstream");

        clientToServer.start();
        serverToClient.start();
        serverToClient.join();
        closeQuietly(upstream);
        closeQuietly(client);
        clientToServer.join(1_000L);
    }

    private static void copy(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[16 * 1024];
        for (int count; (count = input.read(buffer)) != -1; ) {
            output.write(buffer, 0, count);
            output.flush();
        }
    }

    private static byte[] readHeader(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        int state = 0;
        while (output.size() < MAX_HEADER_BYTES) {
            int value = input.read();
            if (value < 0) return output.size() == 0 ? null : null;
            output.write(value);
            if (state == 0 && value == '\r') state = 1;
            else if (state == 1 && value == '\n') state = 2;
            else if (state == 2 && value == '\r') state = 3;
            else if (state == 3 && value == '\n') return output.toByteArray();
            else state = value == '\r' ? 1 : 0;
        }
        throw new IOException("HTTP header exceeded limit");
    }

    private static byte[] readInitialTlsRecord(PushbackInputStream input) throws IOException {
        byte[] prefix = new byte[5];
        int count = readSome(input, prefix);
        if (count < 5 || (prefix[0] & 0xFF) != 0x16 || (prefix[1] & 0xFF) != 0x03) {
            if (count > 0) input.unread(prefix, 0, count);
            return null;
        }
        int length = ((prefix[3] & 0xFF) << 8) | (prefix[4] & 0xFF);
        if (length <= 0 || length > MAX_TLS_RECORD_BYTES) {
            input.unread(prefix);
            return null;
        }
        byte[] remainder = new byte[length];
        int bodyCount;
        try {
            bodyCount = readSome(input, remainder);
        } catch (IOException e) {
            input.unread(prefix);
            throw e;
        }
        if (bodyCount != length) {
            if (bodyCount > 0) input.unread(remainder, 0, bodyCount);
            input.unread(prefix);
            return null;
        }
        byte[] record = new byte[5 + length];
        System.arraycopy(prefix, 0, record, 0, 5);
        System.arraycopy(remainder, 0, record, 5, length);
        return record;
    }

    private static int readSome(InputStream input, byte[] buffer) throws IOException {
        int offset = 0;
        while (offset < buffer.length) {
            int count = input.read(buffer, offset, buffer.length - offset);
            if (count < 0) break;
            offset += count;
        }
        return offset;
    }

    private static byte[] readExactly(InputStream input, int length) throws IOException {
        byte[] body = new byte[length];
        int count = readSome(input, body);
        return count == length ? body : null;
    }

    private static String rawPathAndQuery(URI uri) {
        String path = uri.getRawPath();
        if (path == null || path.isEmpty()) path = "/";
        if (uri.getRawQuery() != null) path += "?" + uri.getRawQuery();
        return path;
    }

    private static String headerValue(String[] lines, String wanted) {
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon > 0 && lines[i].substring(0, colon).trim()
                    .equalsIgnoreCase(wanted)) {
                return lines[i].substring(colon + 1).trim();
            }
        }
        return null;
    }

    private static boolean hasHeader(String[] lines, String wanted, String value) {
        String actual = headerValue(lines, wanted);
        return actual != null && actual.equalsIgnoreCase(value);
    }

    private static Authority parseAuthority(String value, int defaultPort) {
        if (value == null || value.trim().isEmpty()) return null;
        String input = value.trim();
        if (input.startsWith("[")) {
            int end = input.indexOf(']');
            if (end < 0) return null;
            String host = input.substring(1, end);
            int port = defaultPort;
            if (end + 1 < input.length() && input.charAt(end + 1) == ':') {
                try { port = Integer.parseInt(input.substring(end + 2)); }
                catch (NumberFormatException e) { return null; }
            }
            return new Authority(host, port);
        }
        int colon = input.lastIndexOf(':');
        if (colon > 0 && input.indexOf(':') == colon) {
            try {
                return new Authority(input.substring(0, colon),
                        Integer.parseInt(input.substring(colon + 1)));
            } catch (NumberFormatException ignored) {
                return new Authority(input, defaultPort);
            }
        }
        return new Authority(input, defaultPort);
    }

    private static void sendError(OutputStream output, int code, String reason) {
        try {
            writeAscii(output, "HTTP/1.1 " + code + " " + reason
                    + "\r\nConnection: close\r\nContent-Length: 0\r\n\r\n");
        } catch (IOException ignored) { }
    }

    private static void writeAscii(OutputStream output, String value) throws IOException {
        output.write(value.getBytes(StandardCharsets.ISO_8859_1));
        output.flush();
    }

    private void report(String message) {
        if (events != null) events.onError(message);
    }

    private static String safeMessage(Exception e) {
        String message = e.getMessage();
        return message == null || message.trim().isEmpty()
                ? e.getClass().getSimpleName() : message;
    }

    @Override public void close() {
        running = false;
        closeQuietly(server);
        for (Socket socket : sockets) closeQuietly(socket);
        sockets.clear();
        workers.shutdownNow();
        if (acceptThread != null) acceptThread.interrupt();
        server = null;
    }

    private static void closeQuietly(Closeable closeable) {
        if (closeable == null) return;
        try { closeable.close(); } catch (IOException ignored) { }
    }

    private static final class Authority {
        final String host;
        final int port;
        Authority(String host, int port) { this.host = host; this.port = port; }
    }

    private static final class HttpRequest {
        String method;
        String version;
        String path;
        String host;
        String authority;
        String query;
        String userAgent;
        long contentLength;
        int port;
    }
}
