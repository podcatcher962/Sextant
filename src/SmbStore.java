/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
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

    /**
     * jcifs 算 NTLMv2 时要 MD4，默认去 new BouncyCastleProvider()，Android 上没有这个类。
     * 这里把只带 MD4 的壳塞给它。必须在使用 MD4 之前完成，所以放静态块。
     */
    static {
        try {
            jcifs.util.Crypto.initProvider(new MiniCrypto());
        } catch (Throwable ignore) {
            // 已经被别的路径初始化过就算了
        }
    }

    private final Remote r;
    private final CIFSContext ctx;
    private final String root;

    SmbStore(Remote r) throws Exception {
        this.r = r;
        // 必须传 true：jcifs-ng 2.1.10 的 BaseConfiguration(boolean) 在 false 分支
        // 不给方言版本设默认值，getMinimumVersion() 返回 null，连接时抛空指针，
        // 表现成 "Failed to connect: 0.0.0.0<00>"。传 true 时 min/max 是 SMB1/SMB210。
        Configuration cfg = new BaseConfiguration(true);
        // 再一个坑：Android 自带 org.bouncycastle 只有 provider，没有 asn1 包，
        // 默认走 SPNEGO 时 NegTokenInit 一初始化就 NoClassDefFoundError。
        // 打开裸 NTLM 就不碰 SPNEGO 了。BaseConfiguration 全是硬编码字段、没有 setter、
        // 也不读系统属性，只能反射改。
        try {
            java.lang.reflect.Field uf = BaseConfiguration.class.getDeclaredField("useRawNTLM");
            uf.setAccessible(true);
            uf.setBoolean(cfg, true);
            java.lang.reflect.Field vf = BaseConfiguration.class.getDeclaredField("minimumVersion");
            vf.setAccessible(true);
            if (vf.get(cfg) == null) vf.set(cfg, jcifs.DialectVersion.SMB202);
        } catch (Throwable ignore) {
            // 反射失败就还是走原来的路，至少不会比之前更差
        }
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
