/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/** WebDAV：PROPFIND 列目录，GET/PUT 传文件，MKCOL/DELETE/MOVE 管结构。 */
public class DavStore implements Store {

    private final Remote r;
    private final String base;
    private final String root;

    DavStore(Remote r) {
        this.r = r;
        this.base = (r.tls ? "https://" : "http://") + r.host
                + (r.port > 0 ? ":" + r.port : "");
        this.root = norm(r.path);
    }

    private Map<String, String> head() {
        Map<String, String> h = new HashMap<String, String>();
        if (r.user != null && r.user.length() > 0) {
            String raw = r.user + ":" + (r.pass == null ? "" : r.pass);
            h.put("Authorization", "Basic "
                    + android.util.Base64.encodeToString(raw.getBytes(), android.util.Base64.NO_WRAP));
        }
        return h;
    }

    private String url(String path, boolean dir) {
        String p = path;
        if (dir && !p.endsWith("/")) p = p + "/";
        return base + encPath(p);
    }

    @Override
    public List<Entry> list(String dir) throws Exception {
        String self = norm(dir.length() == 0 ? "/" : dir);
        String body = "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                + "<d:propfind xmlns:d=\"DAV:\"><d:prop>"
                + "<d:displayname/><d:getcontentlength/><d:getlastmodified/>"
                + "<d:resourcetype/>"
                + "</d:prop></d:propfind>";
        Map<String, String> h = head();
        h.put("Depth", "1");
        h.put("Content-Type", "application/xml; charset=utf-8");
        Http.Resp resp = Http.req("PROPFIND", url(dir, true), h, body.getBytes("UTF-8"),
                r.insecure);
        if (resp.code == 401) throw new Exception(L.t("用户名或密码不对（401）", "Wrong username or password (401)"));
        if (resp.code == 404) throw new Exception(L.t("路径不存在（404）：", "Path not found (404): ") + dir);
        if (resp.code >= 400) throw new Exception(L.t("服务器返回 ", "Server returned ") + resp.code);
        return parse(resp.body, self);
    }

    private List<Entry> parse(byte[] xml, String self) throws Exception {
        ArrayList<Entry> out = new ArrayList<Entry>();
        XmlPullParser xp = Xml.newPullParser();
        xp.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        xp.setInput(new ByteArrayInputStream(xml), "UTF-8");

        String href = null, len = null, mod = null, disp = null;
        boolean isDir = false;

        int ev = xp.getEventType();
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                String n = xp.getName();
                if ("response".equals(n)) {
                    href = null;
                    len = null;
                    mod = null;
                    disp = null;
                    isDir = false;
                } else if ("href".equals(n)) {
                    href = xp.nextText().trim();
                } else if ("getcontentlength".equals(n)) {
                    len = xp.nextText().trim();
                } else if ("getlastmodified".equals(n)) {
                    mod = xp.nextText().trim();
                } else if ("displayname".equals(n)) {
                    disp = xp.nextText().trim();
                } else if ("collection".equals(n)) {
                    isDir = true;
                }
            } else if (ev == XmlPullParser.END_TAG && "response".equals(xp.getName())) {
                String p = pathOf(href);
                if (p.length() > 0 && !p.equals(self)) {
                    String nm = p.substring(p.lastIndexOf('/') + 1);
                    if (nm.length() == 0) nm = p;
                    long sz = -1;
                    if (!isDir && len != null) {
                        try {
                            sz = Long.parseLong(len);
                        } catch (Exception ignored) {
                        }
                    }
                    out.add(Entry.of(nm, p, isDir, sz, date(mod)));
                }
            }
            ev = xp.next();
        }
        return out;
    }

    @Override
    public void get(String path, File dst, Prog p) throws Exception {
        FileOutputStream fo = new FileOutputStream(dst);
        try {
            Http.Resp resp = Http.down("GET", url(path, false), head(), fo, r.insecure);
            if (resp.code >= 400) throw new Exception(L.t("下载失败：", "Download failed: ") + resp.code);
        } finally {
            try {
                fo.close();
            } catch (Exception ignored) {
            }
        }
        if (p != null) p.at(dst.length(), dst.length());
    }

    @Override
    public void put(File src, String path, Prog p) throws Exception {
        Map<String, String> h = head();
        h.put("Content-Type", "application/octet-stream");
        FileInputStream in = new FileInputStream(src);
        try {
            Http.Resp resp = Http.up("PUT", url(path, false), h, in, src.length(), r.insecure);
            if (resp.code >= 400) throw new Exception(L.t("上传失败：", "Upload failed: ") + resp.code);
        } finally {
            try {
                in.close();
            } catch (Exception ignored) {
            }
        }
        if (p != null) p.at(src.length(), src.length());
    }

    @Override
    public void mkdir(String path) throws Exception {
        Http.Resp resp = Http.req("MKCOL", url(path, false), head(), null, r.insecure);
        if (resp.code >= 400 && resp.code != 405) {
            throw new Exception(L.t("新建文件夹失败：", "Create folder failed: ") + resp.code);
        }
    }

    @Override
    public void rm(String path, boolean dir) throws Exception {
        Http.Resp resp = Http.req("DELETE", url(path, dir), head(), null, r.insecure);
        if (resp.code >= 400) throw new Exception(L.t("删除失败：", "Delete failed: ") + resp.code);
    }

    @Override
    public void mv(String from, String to) throws Exception {
        Map<String, String> h = head();
        h.put("Destination", base + encPath(to));
        h.put("Overwrite", "T");
        Http.Resp resp = Http.req("MOVE", url(from, false), h, null, r.insecure);
        if (resp.code >= 400) throw new Exception(L.t("改名失败：", "Rename failed: ") + resp.code);
    }

    @Override
    public void close() {
    }

    // ------------------------------------------------------------ 工具

    static String norm(String p) {
        if (p == null) return "";
        p = p.trim();
        if (p.length() == 0) return "";
        if (!p.startsWith("/")) p = "/" + p;
        while (p.length() > 1 && p.endsWith("/")) p = p.substring(0, p.length() - 1);
        return "/".equals(p) ? "" : p;
    }

    static String encPath(String p) {
        String[] seg = p.split("/", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < seg.length; i++) {
            if (i > 0) sb.append('/');
            sb.append(encSeg(seg[i]));
        }
        return sb.toString();
    }

    static String encSeg(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("%7E", "~");
        } catch (Exception e) {
            return s;
        }
    }

    /** href 可能是完整 URL、带前缀的路径、或者已编码的路径，统一成解码后的绝对路径。 */
    private String pathOf(String href) {
        if (href == null || href.length() == 0) return "";
        String p = href;
        if (p.startsWith("http://") || p.startsWith("https://")) {
            try {
                p = new URL(p).getPath();
            } catch (Exception ignored) {
            }
        }
        try {
            p = URLDecoder.decode(p, "UTF-8");
        } catch (Exception ignored) {
        }
        return norm(p);
    }

    private static long date(String s) {
        if (s == null || s.length() == 0) return 0;
        String[] pats = {"EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, dd MMM yyyy HH:mm:ss Z",
                "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"};
        for (String p : pats) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(p, Locale.US);
                f.setTimeZone(TimeZone.getTimeZone("GMT"));
                return f.parse(s).getTime();
            } catch (Exception ignored) {
            }
        }
        return 0;
    }
}
