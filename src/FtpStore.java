/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * FTP：自己走 Socket，不引库。控制连接发命令，数据连接走 PASV。
 *
 * 列目录优先 MLSD（能拿到精确大小和时间），服务器不支持时退回 LIST 解析
 * Unix 的 ls -l 输出。中文靠 OPTS UTF8 ON。
 */
public class FtpStore implements Store {

    private final Remote r;
    private Socket ctl;
    private BufferedReader in;
    private OutputStream out;
    private int last;

    FtpStore(Remote r) throws Exception {
        this.r = r;
        open();
    }

    private void open() throws Exception {
        ctl = new Socket();
        ctl.connect(new InetSocketAddress(r.host, r.port > 0 ? r.port : 21), 15000);
        ctl.setSoTimeout(30000);
        in = new BufferedReader(new InputStreamReader(ctl.getInputStream(), "UTF-8"));
        out = ctl.getOutputStream();
        resp();
        if (last != 220) throw new Exception(L.t("服务器没有准备好：", "Server not ready: ") + last);

        cmd("USER " + nz(r.user));
        if (last == 331) {
            cmd("PASS " + nz(r.pass));
        }
        if (last != 230) throw new Exception(L.t("登录失败（", "Login failed (") + last + L.t("），检查用户名和密码", "), check username and password"));

        try {
            cmd("OPTS UTF8 ON");
        } catch (Exception ignored) {
        }
        cmd("TYPE I");
        if (last != 200) throw new Exception(L.t("切二进制模式失败：", "Binary mode failed: ") + last);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private String resp() throws IOException {
        String line = in.readLine();
        if (line == null) throw new IOException(L.t("连接被服务器断开", "Connection closed by server"));
        StringBuilder sb = new StringBuilder(line);
        if (line.length() >= 4 && line.charAt(3) == '-') {
            String code = line.substring(0, 3);
            while (true) {
                String l = in.readLine();
                if (l == null) break;
                sb.append('\n').append(l);
                if (l.startsWith(code + " ")) break;
            }
        }
        try {
            last = Integer.parseInt(sb.substring(0, 3));
        } catch (Exception e) {
            last = -1;
        }
        return sb.toString();
    }

    private String cmd(String c) throws IOException {
        out.write((c + "\r\n").getBytes("UTF-8"));
        out.flush();
        return resp();
    }

    private void cwd(String dir) throws IOException {
        cmd("CWD " + (dir.length() == 0 ? "/" : dir));
        if (last != 250) throw new IOException(L.t("进不去目录：", "Can't enter directory: ") + dir + "（" + last + "）");
    }

    private Socket pasv() throws Exception {
        String s = cmd("PASV");
        if (last != 227) throw new Exception(L.t("服务器不支持被动模式：", "Server doesn't support passive mode: ") + last);
        int a = s.indexOf('('), b = s.indexOf(')');
        if (a < 0 || b < 0) throw new Exception(L.t("看不懂 PASV 应答：", "Unreadable PASV reply: ") + s);
        String[] n = s.substring(a + 1, b).split(",");
        String host = n[0].trim() + "." + n[1].trim() + "." + n[2].trim() + "." + n[3].trim();
        int port = Integer.parseInt(n[4].trim()) * 256 + Integer.parseInt(n[5].trim());
        Socket d = new Socket();
        d.connect(new InetSocketAddress(host, port), 15000);
        d.setSoTimeout(60000);
        return d;
    }

    private static String parent(String path) {
        int i = path.lastIndexOf('/');
        return i <= 0 ? "/" : path.substring(0, i);
    }

    private static String leaf(String path) {
        int i = path.lastIndexOf('/');
        return i < 0 ? path : path.substring(i + 1);
    }

    @Override
    public List<Entry> list(String dir) throws Exception {
        cwd(dir.length() == 0 ? "/" : dir);
        Socket d = pasv();
        cmd("MLSD");
        boolean mlsd = last == 150 || last == 125;
        if (!mlsd) {
            try {
                d.close();
            } catch (Exception ignored) {
            }
            d = pasv();
            cmd("LIST");
            if (last != 150 && last != 125) {
                d.close();
                throw new Exception(L.t("列目录失败：", "Listing failed: ") + last);
            }
        }
        ArrayList<Entry> out = new ArrayList<Entry>();
        BufferedReader dr = new BufferedReader(
                new InputStreamReader(d.getInputStream(), "UTF-8"));
        try {
            String line;
            while ((line = dr.readLine()) != null) {
                if (line.length() == 0) continue;
                if (line.startsWith("total ")) continue;
                Entry e = mlsd ? parseMlsd(line, dir) : parseList(line, dir);
                if (e != null) out.add(e);
            }
        } finally {
            try {
                dr.close();
            } catch (Exception ignored) {
            }
            try {
                d.close();
            } catch (Exception ignored) {
            }
        }
        resp();     // 226
        return out;
    }

    private Entry parseMlsd(String line, String dir) {
        int sp = line.indexOf(' ');
        if (sp <= 0) return null;
        String facts = line.substring(0, sp);
        String name = line.substring(sp + 1).trim();
        if (name.length() == 0 || ".".equals(name) || "..".equals(name)) return null;
        boolean isDir = false;
        long size = -1, mtime = 0;
        for (String f : facts.split(";")) {
            int eq = f.indexOf('=');
            if (eq <= 0) continue;
            String k = f.substring(0, eq).toLowerCase(Locale.US);
            String v = f.substring(eq + 1);
            if ("type".equals(k)) {
                isDir = v.startsWith("dir");
            } else if ("size".equals(k)) {
                try {
                    size = Long.parseLong(v);
                } catch (Exception ignored) {
                }
            } else if ("modify".equals(k)) {
                mtime = ymd(v);
            }
        }
        String p = ("/".equals(dir) ? "" : dir) + "/" + name;
        return Entry.of(name, p, isDir, isDir ? -1 : size, mtime);
    }

    private Entry parseList(String line, String dir) {
        String[] f = line.trim().split("\\s+", 9);
        if (f.length < 9) return null;
        String perm = f[0];
        if (perm.length() == 0) return null;
        char c0 = perm.charAt(0);
        if (c0 != '-' && c0 != 'd' && c0 != 'l') return null;
        String name = f[8];
        int arrow = name.indexOf(" -> ");
        if (arrow > 0) name = name.substring(0, arrow);
        if (name.length() == 0 || ".".equals(name) || "..".equals(name)) return null;
        boolean isDir = c0 == 'd';
        long size = -1;
        try {
            size = Long.parseLong(f[4]);
        } catch (Exception ignored) {
        }
        String p = ("/".equals(dir) ? "" : dir) + "/" + name;
        return Entry.of(name, p, isDir, isDir ? -1 : size, 0);
    }

    @Override
    public void get(String path, File dst, Prog p) throws Exception {
        cwd(parent(path));
        Socket d = pasv();
        cmd("RETR " + leaf(path));
        if (last != 150 && last != 125) {
            d.close();
            throw new Exception(L.t("下载失败：", "Download failed: ") + last);
        }
        FileOutputStream fo = new FileOutputStream(dst);
        try {
            InputStream is = d.getInputStream();
            byte[] buf = new byte[32768];
            int k;
            while ((k = is.read(buf)) > 0) fo.write(buf, 0, k);
        } finally {
            try {
                fo.close();
            } catch (Exception ignored) {
            }
            try {
                d.close();
            } catch (Exception ignored) {
            }
        }
        resp();
        if (last >= 400) throw new Exception(L.t("下载未完成：", "Download incomplete: ") + last);
        if (p != null) p.at(dst.length(), dst.length());
    }

    @Override
    public void put(File src, String path, Prog p) throws Exception {
        cwd(parent(path));
        Socket d = pasv();
        cmd("STOR " + leaf(path));
        if (last != 150 && last != 125) {
            d.close();
            throw new Exception(L.t("上传失败：", "Upload failed: ") + last);
        }
        FileInputStream fi = new FileInputStream(src);
        try {
            OutputStream os = d.getOutputStream();
            byte[] buf = new byte[32768];
            int k;
            while ((k = fi.read(buf)) > 0) os.write(buf, 0, k);
            os.flush();
        } finally {
            try {
                fi.close();
            } catch (Exception ignored) {
            }
            try {
                d.close();
            } catch (Exception ignored) {
            }
        }
        resp();
        if (last >= 400) throw new Exception(L.t("上传未完成：", "Upload incomplete: ") + last);
        if (p != null) p.at(src.length(), src.length());
    }

    @Override
    public void mkdir(String path) throws Exception {
        cmd("MKD " + path);
        if (last != 257 && last != 250) throw new Exception(L.t("新建文件夹失败：", "Create folder failed: ") + last);
    }

    @Override
    public void rm(String path, boolean dir) throws Exception {
        cmd((dir ? "RMD " : "DELE ") + path);
        if (last != 250 && last != 200) throw new Exception(L.t("删除失败：", "Delete failed: ") + last);
    }

    @Override
    public void mv(String from, String to) throws Exception {
        cmd("RNFR " + from);
        if (last != 350) throw new Exception(L.t("改名第一步失败：", "Rename step 1 failed: ") + last);
        cmd("RNTO " + to);
        if (last != 250) throw new Exception(L.t("改名失败：", "Rename failed: ") + last);
    }

    @Override
    public void close() {
        try {
            cmd("QUIT");
        } catch (Exception ignored) {
        }
        try {
            ctl.close();
        } catch (Exception ignored) {
        }
    }

    /** MLSD 的 modify 是 20240101120000，也见过带 .sss 的。 */
    private static long ymd(String v) {
        if (v == null || v.length() < 8) return 0;
        String s = v;
        int dot = s.indexOf('.');
        if (dot > 0) s = s.substring(0, dot);
        String pat = s.length() >= 14 ? "yyyyMMddHHmmss" : "yyyyMMddHHmm";
        try {
            SimpleDateFormat f = new SimpleDateFormat(pat, Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            return f.parse(s.substring(0, pat.length())).getTime();
        } catch (Exception e) {
            return 0;
        }
    }
}
