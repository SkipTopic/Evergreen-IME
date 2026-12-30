package com.skiptopic.evergreen;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import org.spongycastle.crypto.tls.TlsClientProtocol;

/**
 * Minimal HTTP/1.1 client over the pure-Java TLS connection. Supports
 * Content-Length, chunked transfer encoding and Server-Sent Events.
 */
class HttpClient {
    private HttpClient() {}

    static class Response {
        int code;
        String statusLine = "";
        Map<String, String> headers = new HashMap<String, String>();
        InputStream body;
        Socket socket;

        String header(String name) {
            return headers.get(name.toLowerCase(Locale.US));
        }

        String readBodyText(int maxBytes) {
            if (body == null) return "";
            try {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[1024];
                int n;
                while (bos.size() < maxBytes
                        && (n = body.read(buf, 0, Math.min(buf.length, maxBytes - bos.size()))) > 0) {
                    bos.write(buf, 0, n);
                }
                return new String(bos.toByteArray(), "UTF-8");
            } catch (Throwable t) {
                return "";
            }
        }

        void close() {
            if (socket != null) {
                try { socket.close(); } catch (Throwable ignore) {}
            }
        }
    }

    static Response request(String host, int port, boolean insecure, String method, String path,
                            Map<String, String> headers, byte[] body, int connectTimeoutMs, int readTimeoutMs)
            throws IOException {
        return request(host, port, insecure, method, path, headers, body, connectTimeoutMs, readTimeoutMs, null);
    }

    /** The optional call lets "stop" close the socket even while connecting / doing the TLS handshake. */
    static Response request(String host, int port, boolean insecure, String method, String path,
                            Map<String, String> headers, byte[] body, int connectTimeoutMs, int readTimeoutMs,
                            VoiceApi.Call call)
            throws IOException {
        Response resp = new Response();
        InetAddress addr = resolveIPv4(host);
        Socket sock = new Socket();
        resp.socket = sock;
        if (call != null) {
            call.sock = sock;
            if (call.aborted) {
                try { sock.close(); } catch (Throwable ignore) {}
                throw new IOException("已停止");
            }
        }
        sock.connect(new InetSocketAddress(addr, port), connectTimeoutMs);
        sock.setSoTimeout(readTimeoutMs);
        try { sock.setTcpNoDelay(true); } catch (Throwable ignore) {}

        TlsClientProtocol tls = new TlsClientProtocol(
                sock.getInputStream(), sock.getOutputStream(), new SecureRandom());
        PinnedTlsClient client = new PinnedTlsClient(host, insecure);
        try {
            tls.connect(client);
        } catch (IOException e) {
            if (client.verifyError != null) {
                throw new IOException("证书校验失败：" + client.verifyError);
            }
            throw e;
        }

        OutputStream out = tls.getOutputStream();
        StringBuffer sb = new StringBuffer();
        sb.append(method).append(' ').append(path).append(" HTTP/1.1\r\n");
        sb.append("Host: ").append(host);
        if (port != 443) sb.append(':').append(port);
        sb.append("\r\n");
        sb.append("User-Agent: EvergreenIME/0.1\r\n");
        sb.append("Accept-Encoding: identity\r\n");
        sb.append("Connection: close\r\n");
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                sb.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
            }
        }
        if (body != null) {
            sb.append("Content-Length: ").append(body.length).append("\r\n");
        }
        sb.append("\r\n");
        out.write(sb.toString().getBytes("ISO-8859-1"));
        if (body != null) out.write(body);
        out.flush();

        BufferedInputStream in = new BufferedInputStream(tls.getInputStream(), 4096);
        String status = readLine(in);
        if (status == null || status.length() == 0) {
            throw new IOException("服务器没有响应");
        }
        resp.statusLine = status;
        int sp1 = status.indexOf(' ');
        if (sp1 > 0) {
            String rest = status.substring(sp1 + 1).trim();
            int sp2 = rest.indexOf(' ');
            String codeStr = sp2 > 0 ? rest.substring(0, sp2) : rest;
            try { resp.code = Integer.parseInt(codeStr.trim()); } catch (Throwable ignore) {}
        }
        while (true) {
            String line = readLine(in);
            if (line == null || line.length() == 0) break;
            int colon = line.indexOf(':');
            if (colon > 0) {
                String k = line.substring(0, colon).trim().toLowerCase(Locale.US);
                String v = line.substring(colon + 1).trim();
                resp.headers.put(k, v);
            }
        }
        String te = resp.header("transfer-encoding");
        if (te != null && te.toLowerCase(Locale.US).indexOf("chunked") >= 0) {
            resp.body = new ChunkedInputStream(in);
        } else {
            String cl = resp.header("content-length");
            if (cl != null) {
                try {
                    resp.body = new LimitedInputStream(in, Long.parseLong(cl.trim()));
                } catch (Throwable t) {
                    resp.body = in;
                }
            } else {
                resp.body = in;
            }
        }
        return resp;
    }

    static InetAddress resolveIPv4(String host) throws IOException {
        InetAddress[] all = InetAddress.getAllByName(host);
        if (all == null || all.length == 0) throw new IOException("无法解析域名 " + host);
        for (int i = 0; i < all.length; i++) {
            byte[] b = all[i].getAddress();
            if (b != null && b.length == 4) return all[i];
        }
        return all[0];
    }

    /** Reads one line as UTF-8 bytes (works for HTTP headers and SSE data lines). */
    static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        while (true) {
            int c = in.read();
            if (c < 0) {
                return bos.size() == 0 ? null : new String(bos.toByteArray(), "UTF-8");
            }
            if (c == '\n') break;
            if (c != '\r') bos.write(c);
            if (bos.size() > 32768) break;
        }
        return new String(bos.toByteArray(), "UTF-8");
    }

    // ------------------------------------------------------------ SSE events
    static class SseEvent {
        String event;
        String data;
    }

    static SseEvent nextSseEvent(InputStream in) throws IOException {
        String eventName = null;
        StringBuffer data = new StringBuffer();
        boolean hasData = false;
        while (true) {
            String line = readLine(in);
            if (line == null) {
                if (hasData || eventName != null) {
                    SseEvent e = new SseEvent();
                    e.event = eventName;
                    e.data = data.toString();
                    return e;
                }
                return null;
            }
            if (line.length() == 0) {
                if (hasData || eventName != null) {
                    SseEvent e = new SseEvent();
                    e.event = eventName;
                    e.data = data.toString();
                    return e;
                }
                continue;
            }
            if (line.charAt(0) == ':') continue; // comment / keepalive
            if (line.startsWith("event:")) {
                eventName = line.substring(6).trim();
            } else if (line.startsWith("data:")) {
                String d = line.substring(5);
                if (d.startsWith(" ")) d = d.substring(1);
                if (hasData) data.append('\n');
                data.append(d);
                hasData = true;
            }
        }
    }

    // ----------------------------------------------------------- body streams
    static class LimitedInputStream extends InputStream {
        private final InputStream in;
        private long remaining;

        LimitedInputStream(InputStream in, long length) {
            this.in = in;
            this.remaining = length;
        }

        public int read() throws IOException {
            if (remaining <= 0) return -1;
            int c = in.read();
            if (c >= 0) remaining--;
            return c;
        }

        public int read(byte[] b, int off, int len) throws IOException {
            if (remaining <= 0) return -1;
            int n = in.read(b, off, (int) Math.min(len, remaining));
            if (n > 0) remaining -= n;
            return n;
        }
    }

    static class ChunkedInputStream extends InputStream {
        private final InputStream in;
        private long remaining = 0;
        private boolean eof = false;

        ChunkedInputStream(InputStream in) {
            this.in = in;
        }

        public int read() throws IOException {
            if (eof) return -1;
            byte[] one = new byte[1];
            int n = read(one, 0, 1);
            return n < 0 ? -1 : (one[0] & 0xff);
        }

        public int read(byte[] b, int off, int len) throws IOException {
            if (eof) return -1;
            if (len == 0) return 0;
            if (remaining == 0) {
                String line;
                do {
                    line = readLine(in);
                    if (line == null) { eof = true; return -1; }
                } while (line.length() == 0);
                int semi = line.indexOf(';');
                if (semi >= 0) line = line.substring(0, semi);
                line = line.trim();
                long size;
                try {
                    size = Long.parseLong(line, 16);
                } catch (NumberFormatException e) {
                    throw new IOException("bad chunk size: " + line);
                }
                if (size == 0) {
                    // consume trailers until the empty line
                    while (true) {
                        String t = readLine(in);
                        if (t == null || t.length() == 0) break;
                    }
                    eof = true;
                    return -1;
                }
                remaining = size;
            }
            int toRead = (int) Math.min(len, remaining);
            int n = in.read(b, off, toRead);
            if (n < 0) throw new IOException("unexpected EOF in chunk");
            remaining -= n;
            if (remaining == 0) {
                readLine(in); // trailing CRLF after chunk data
            }
            return n;
        }
    }
}
