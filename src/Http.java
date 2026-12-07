/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.security.cert.X509Certificate;
import java.util.HashMap;
import java.util.Map;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * 一个只够 WebDAV 用的小 HTTP 客户端。
 *
 * 为什么不用 HttpURLConnection：它不接受 PROPFIND / MKCOL / MOVE 这些方法，
 * setRequestMethod 会直接抛 ProtocolException。Android 上没别的选择，
 * 又不想为了几个 HTTP 请求再拉一个 OkHttp 进来。
 *
 * 支持：http / https、chunked 响应、Content-Length 响应、3xx 跟随（最多 3 跳）、
 * 请求体与响应体走流（大文件不占内存）、可选忽略证书错误（群晖自签证书）。
 */
public class Http {

    public static class Resp {
        public int code;
        public final Map<String, String> head = new HashMap<String, String>();
        public byte[] body = new byte[0];

        public String text() {
            try {
                return new String(body, "UTF-8");
            } catch (Exception e) {
                return "";
            }
        }

        public String header(String k) {
            for (Map.Entry<String, String> e : head.entrySet()) {
                if (e.getKey().equalsIgnoreCase(k)) return e.getValue();
            }
            return null;
        }
    }

    private static final int CONNECT_TIMEOUT = 15000;
    private static final int READ_TIMEOUT = 60000;

    /** 响应体读进内存（PROPFIND 这类小应答）。 */
    public static Resp req(String method, String url, Map<String, String> hdr,
                           byte[] body, boolean insecure) throws IOException {
        return exchange(method, url, hdr,
                body == null ? null : new java.io.ByteArrayInputStream(body),
                body == null ? 0 : body.length, null, insecure);
    }

    /** 请求体走流（上传大文件）。 */
    public static Resp up(String method, String url, Map<String, String> hdr,
                          InputStream in, long len, boolean insecure) throws IOException {
        return exchange(method, url, hdr, in, len, null, insecure);
    }

    /** 响应体直接写进 out（下载大文件）。 */
    public static Resp down(String method, String url, Map<String, String> hdr,
                            OutputStream out, boolean insecure) throws IOException {
        return exchange(method, url, hdr, null, 0, out, insecure);
    }

    private static Resp exchange(String method, String url, Map<String, String> hdr,
                                 InputStream bodyIn, long bodyLen,
                                 OutputStream bodyOut, boolean insecure) throws IOException {
        String u = url;
        for (int hop = 0; hop < 4; hop++) {
            Resp r = once(method, u, hdr, bodyIn, bodyLen, bodyOut, insecure);
            boolean redirect = r.code == 301 || r.code == 302 || r.code == 303
                    || r.code == 307 || r.code == 308;
            if (!redirect) return r;
            String loc = r.header("Location");
            if (loc == null) return r;
            u = resolve(u, loc);
            if (r.code == 303) {
                method = "GET";
                bodyIn = null;
                bodyLen = 0;
            }
        }
        throw new IOException(L.t("重定向次数过多", "Too many redirects"));
    }

    private static String resolve(String base, String loc) {
        try {
            if (loc.startsWith("http://") || loc.startsWith("https://")) return loc;
            return new URL(new URL(base), loc).toString();
        } catch (Exception e) {
            return loc;
        }
    }

    private static Resp once(String method, String url, Map<String, String> hdr,
                             InputStream bodyIn, long bodyLen,
                             OutputStream bodyOut, boolean insecure) throws IOException {
        URL u = new URL(url);
        boolean tls = "https".equalsIgnoreCase(u.getProtocol());
        String host = u.getHost();
        int port = u.getPort() > 0 ? u.getPort() : (tls ? 443 : 80);
        String path = u.getFile();
        if (path == null || path.length() == 0) path = "/";

        Socket s;
        if (tls) {
            SSLSocketFactory f = insecure
                    ? trustAll() : (SSLSocketFactory) SSLSocketFactory.getDefault();
            SSLSocket ss = (SSLSocket) f.createSocket();
            ss.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT);
            ss.startHandshake();
            s = ss;
        } else {
            s = new Socket();
            s.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT);
        }
        try {
            s.setSoTimeout(READ_TIMEOUT);

            StringBuilder h = new StringBuilder();
            h.append(method).append(' ').append(path).append(" HTTP/1.1\r\n");
            h.append("Host: ").append(host);
            if ((tls && port != 443) || (!tls && port != 80)) h.append(':').append(port);
            h.append("\r\n");
            h.append("Connection: close\r\n");
            h.append("Accept: */*\r\n");
            if (hdr != null) {
                for (Map.Entry<String, String> e : hdr.entrySet()) {
                    h.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
                }
            }
            if (bodyIn != null) {
                h.append("Content-Length: ").append(bodyLen).append("\r\n");
            }
            h.append("\r\n");

            OutputStream os = s.getOutputStream();
            os.write(h.toString().getBytes("UTF-8"));
            if (bodyIn != null) {
                byte[] buf = new byte[32768];
                long left = bodyLen;
                while (left > 0) {
                    int k = bodyIn.read(buf, 0, (int) Math.min(buf.length, left));
                    if (k < 0) break;
                    os.write(buf, 0, k);
                    left -= k;
                }
            }
            os.flush();

            return read(s.getInputStream(), bodyOut);
        } finally {
            try {
                s.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static Resp read(InputStream in, OutputStream bodyOut) throws IOException {
        Resp r = new Resp();
        String status = line(in);
        if (status == null) throw new IOException(L.t("服务器没有应答", "No response from the server"));
        String[] sp = status.split(" ");
        if (sp.length < 2) throw new IOException(L.t("应答看不懂：" + status, "Unreadable reply: " + status));
        try {
            r.code = Integer.parseInt(sp[1].trim());
        } catch (Exception e) {
            throw new IOException(L.t("状态码看不懂：" + status, "Unreadable status code: " + status));
        }

        String h;
        while ((h = line(in)) != null && h.length() > 0) {
            int i = h.indexOf(':');
            if (i > 0) r.head.put(h.substring(0, i).trim(), h.substring(i + 1).trim());
        }

        if (r.code == 204 || r.code == 304) return r;

        String te = r.header("Transfer-Encoding");
        boolean chunked = te != null && te.toLowerCase().contains("chunked");
        long len = -1;
        if (!chunked) {
            String cl = r.header("Content-Length");
            if (cl != null) {
                try {
                    len = Long.parseLong(cl.trim());
                } catch (Exception ignored) {
                }
            }
        }

        if (bodyOut != null) {
            if (chunked) copyChunked(in, bodyOut);
            else if (len >= 0) copyFixed(in, bodyOut, len);
            else copyRest(in, bodyOut);
            bodyOut.flush();
        } else {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            if (chunked) copyChunked(in, b);
            else if (len >= 0) copyFixed(in, b, len);
            else copyRest(in, b);
            r.body = b.toByteArray();
        }
        return r;
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 8192) break;
        }
        if (c == -1 && b.size() == 0) return null;
        return new String(b.toByteArray(), "UTF-8");
    }

    private static void copyFixed(InputStream in, OutputStream out, long n) throws IOException {
        byte[] buf = new byte[32768];
        long left = n;
        while (left > 0) {
            int k = in.read(buf, 0, (int) Math.min(buf.length, left));
            if (k < 0) break;
            out.write(buf, 0, k);
            left -= k;
        }
    }

    private static void copyRest(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[32768];
        int k;
        while ((k = in.read(buf)) > 0) out.write(buf, 0, k);
    }

    private static void copyChunked(InputStream in, OutputStream out) throws IOException {
        while (true) {
            String sz = line(in);
            if (sz == null) break;
            int semi = sz.indexOf(';');
            if (semi > 0) sz = sz.substring(0, semi);
            sz = sz.trim();
            if (sz.length() == 0) continue;
            long n;
            try {
                n = Long.parseLong(sz, 16);
            } catch (Exception e) {
                break;
            }
            if (n == 0) {
                line(in);
                break;
            }
            copyFixed(in, out, n);
            line(in);
        }
    }

    private static SSLSocketFactory trustAll() {
        try {
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, new TrustManager[]{new X509TrustManager() {
                public void checkClientTrusted(X509Certificate[] c, String a) {
                }

                public void checkServerTrusted(X509Certificate[] c, String a) {
                }

                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }}, new java.security.SecureRandom());
            return ctx.getSocketFactory();
        } catch (Exception e) {
            return (SSLSocketFactory) SSLSocketFactory.getDefault();
        }
    }
}
