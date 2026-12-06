package cn.lanlan.sextant;

import jcifs.CIFSContext;
import jcifs.Configuration;
import jcifs.config.BaseConfiguration;
import jcifs.context.BaseContext;
import jcifs.smb.NtlmPasswordAuthenticator;
import jcifs.smb.SmbFile;
import jcifs.smb.SmbFileInputStream;
import jcifs.smb.SmbFileOutputStream;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * SMB：走 jcifs-ng，SMB2 协商是默认开的。
 *
 * 路径写成 smb://主机:端口/共享名/子目录，末尾补斜杠表示目录 —— 少了斜杠
 * jcifs 会把它当文件，listFiles 直接返回 null。
 */
public class SmbStore implements Store {

    private final Remote r;
    private final CIFSContext ctx;
    private final String root;

    SmbStore(Remote r) throws Exception {
        this.r = r;
        Configuration cfg = new BaseConfiguration(false);
        ctx = new BaseContext(cfg).withCredentials(
                new NtlmPasswordAuthenticator(
                        r.domain == null ? "" : r.domain,
                        r.user == null ? "" : r.user,
                        r.pass == null ? "" : r.pass));
        String p = r.path == null ? "" : r.path.trim();
        if (p.length() > 0 && !p.startsWith("/")) p = "/" + p;
        while (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        this.root = "smb://" + r.host + (r.port > 0 ? ":" + r.port : "") + p;
    }

    private SmbFile f(String path, boolean dir) throws Exception {
        String p = path.length() == 0 ? "/" : path;
        String u = root + (p.startsWith("/") ? p : "/" + p);
        if (dir && !u.endsWith("/")) u = u + "/";
        return new SmbFile(u, ctx);
    }

    @Override
    public List<Entry> list(String dir) throws Exception {
        SmbFile d = f(dir, true);
        SmbFile[] fs = d.listFiles();
        ArrayList<Entry> out = new ArrayList<Entry>();
        if (fs == null) return out;
        for (SmbFile s : fs) {
            String nm = s.getName();
            if (nm.endsWith("/")) nm = nm.substring(0, nm.length() - 1);
            if (nm.length() == 0) continue;
            boolean isDir;
            long size = -1, mt = 0;
            try {
                isDir = s.isDirectory();
                if (!isDir) size = s.length();
                mt = s.lastModified();
            } catch (Exception e) {
                continue;
            }
            out.add(Entry.of(nm, ("/".equals(dir) ? "" : dir) + "/" + nm, isDir, size, mt));
        }
        return out;
    }

    @Override
    public void get(String path, File dst, Prog p) throws Exception {
        SmbFile s = f(path, false);
        long total = 0;
        try {
            total = s.length();
        } catch (Exception ignored) {
        }
        InputStream in = new SmbFileInputStream(s);
        FileOutputStream fo = new FileOutputStream(dst);
        try {
            byte[] buf = new byte[32768];
            long done = 0;
            int k;
            while ((k = in.read(buf)) > 0) {
                fo.write(buf, 0, k);
                done += k;
                if (p != null) p.at(done, total);
            }
        } finally {
            try {
                in.close();
            } catch (Exception ignored) {
            }
            try {
                fo.close();
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void put(File src, String path, Prog p) throws Exception {
        SmbFile s = f(path, false);
        OutputStream os = new SmbFileOutputStream(s);
        FileInputStream fi = new FileInputStream(src);
        try {
            byte[] buf = new byte[32768];
            long done = 0;
            int k;
            while ((k = fi.read(buf)) > 0) {
                os.write(buf, 0, k);
                done += k;
                if (p != null) p.at(done, src.length());
            }
            os.flush();
        } finally {
            try {
                fi.close();
            } catch (Exception ignored) {
            }
            try {
                os.close();
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void mkdir(String path) throws Exception {
        f(path, false).mkdir();
    }

    @Override
    public void rm(String path, boolean dir) throws Exception {
        f(path, dir).delete();
    }

    @Override
    public void mv(String from, String to) throws Exception {
        f(from, false).renameTo(f(to, false));
    }

    @Override
    public void close() {
        try {
            ctx.close();
        } catch (Exception ignored) {
        }
    }
}
