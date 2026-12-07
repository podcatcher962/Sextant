/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.util.ArrayList;
import java.util.List;

/**
 * 一条网络存储的配置。
 *
 * 存 SharedPreferences（应用私有目录，别的应用读不到）。密码只做 Base64 编码，
 * 不是加密 —— 这一点在使用说明里写清，别让人误以为有保险箱。
 */
public class Remote {

    public static final int SMB = 0;
    public static final int DAV = 1;
    public static final int FTP = 2;
    public static final int SFTP = 3;

    public static final String[] TYPE_NAME = {"SMB", "WebDAV", "FTP", "SFTP"};
    public static final int[] DEF_PORT = {445, 80, 21, 22};

    public long id;
    public int type;
    public String name = "";
    public String host = "";
    public int port;
    public String path = "";
    public String user = "";
    public String pass = "";
    public String domain = "";      // SMB 的域，可空
    public boolean passive = true;  // FTP 被动模式
    public boolean tls;             // WebDAV 用 https / FTP 用 FTPS
    public boolean insecure;        // 忽略证书错误（群晖这类自签证书用）

    private static final String SP = "sextant_net";
    private static final String KEY = "stores";

    public String typeName() {
        return type >= 0 && type < TYPE_NAME.length ? TYPE_NAME[type] : "?";
    }

    public String url() {
        return host + (port > 0 ? ":" + port : "");
    }

    /** 列表里第二行：类型 + 主机 + 路径。 */
    public String summary() {
        String p = path == null || path.length() == 0 ? "/" : path;
        return typeName() + " · " + url() + p;
    }

    public String id_() {
        return String.valueOf(id);
    }

    // ------------------------------------------------------------ 持久化

    private static String b64(String s) {
        if (s == null) s = "";
        return Base64.encodeToString(s.getBytes(), Base64.NO_WRAP);
    }

    private static String unb64(String s) {
        if (s == null || s.length() == 0) return "";
        try {
            return new String(Base64.decode(s, Base64.NO_WRAP));
        } catch (Exception e) {
            return "";
        }
    }

    private String encode() {
        return id + "|" + type + "|" + port + "|" + (passive ? 1 : 0) + "|"
                + (tls ? 1 : 0) + "|" + (insecure ? 1 : 0) + "|" + b64(name) + "|" + b64(host) + "|"
                + b64(path) + "|" + b64(user) + "|" + b64(pass) + "|" + b64(domain);
    }

    private static Remote decode(String s) {
        String[] a = s.split("\\|", -1);
        if (a.length < 12) return null;
        Remote r = new Remote();
        try {
            r.id = Long.parseLong(a[0]);
            r.type = Integer.parseInt(a[1]);
            r.port = Integer.parseInt(a[2]);
            r.passive = "1".equals(a[3]);
            r.tls = "1".equals(a[4]);
            r.insecure = "1".equals(a[5]);
        } catch (Exception e) {
            return null;
        }
        r.name = unb64(a[6]);
        r.host = unb64(a[7]);
        r.path = unb64(a[8]);
        r.user = unb64(a[9]);
        r.pass = unb64(a[10]);
        r.domain = unb64(a[11]);
        return r;
    }

    public static List<Remote> load(Context c) {
        ArrayList<Remote> out = new ArrayList<Remote>();
        SharedPreferences sp = c.getSharedPreferences(SP, Context.MODE_PRIVATE);
        String all = sp.getString(KEY, "");
        if (all == null || all.length() == 0) return out;
        for (String line : all.split("\n")) {
            if (line.length() == 0) continue;
            Remote r = decode(line);
            if (r != null) out.add(r);
        }
        return out;
    }

    public static void save(Context c, List<Remote> list) {
        StringBuilder sb = new StringBuilder();
        for (Remote r : list) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(r.encode());
        }
        c.getSharedPreferences(SP, Context.MODE_PRIVATE).edit()
                .putString(KEY, sb.toString()).apply();
    }

    public static Remote byId(Context c, long id) {
        for (Remote r : load(c)) if (r.id == id) return r;
        return null;
    }
}
