/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.SftpATTRS;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Vector;

/** SFTP：走 JSch。现代 OpenSSH 默认禁 ssh-rsa，用 mwiede 的 0.2.20 才有 rsa-sha2。 */
public class SftpStore implements Store {

    private final Remote r;
    private Session session;
    private ChannelSftp ch;

    SftpStore(Remote r) throws Exception {
        this.r = r;
        JSch j = new JSch();
        session = j.getSession(r.user == null ? "" : r.user,
                r.host, r.port > 0 ? r.port : 22);
        if (r.pass != null && r.pass.length() > 0) session.setPassword(r.pass);
        session.setConfig("StrictHostKeyChecking", "no");
        session.setConfig("PreferredAuthentications", "password,keyboard-interactive");
        session.setTimeout(20000);
        session.connect(20000);
        ch = (ChannelSftp) session.openChannel("sftp");
        ch.connect(20000);
    }

    @Override
    public List<Entry> list(String dir) throws Exception {
        String d = dir.length() == 0 ? "/" : dir;
        Vector<?> v = ch.ls(d);
        ArrayList<Entry> out = new ArrayList<Entry>();
        for (int i = 0; i < v.size(); i++) {
            Object o = v.elementAt(i);
            if (!(o instanceof ChannelSftp.LsEntry)) continue;
            ChannelSftp.LsEntry le = (ChannelSftp.LsEntry) o;
            String nm = le.getFilename();
            if (".".equals(nm) || "..".equals(nm)) continue;
            SftpATTRS a = le.getAttrs();
            boolean isDir = a.isDir();
            long size = isDir ? -1 : a.getSize();
            long mt = a.getMTime() * 1000L;
            out.add(Entry.of(nm, ("/".equals(d) ? "" : d) + "/" + nm, isDir, size, mt));
        }
        return out;
    }

    @Override
    public void get(String path, File dst, Prog p) throws Exception {
        long total = 0;
        try {
            total = ch.stat(path).getSize();
        } catch (Exception ignored) {
        }
        InputStream in = ch.get(path);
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
        FileInputStream fi = new FileInputStream(src);
        try {
            ch.put(fi, path, new Mon(p));
        } finally {
            try {
                fi.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static class Mon implements com.jcraft.jsch.SftpProgressMonitor {
        private final Prog p;
        private long done;

        Mon(Prog p) {
            this.p = p;
        }

        public void init(int op, String src, String dest, long max) {
        }

        public boolean count(long c) {
            done += c;
            if (p != null) p.at(done, 0);
            return true;
        }

        public void end() {
        }
    }

    @Override
    public void mkdir(String path) throws Exception {
        ch.mkdir(path);
    }

    @Override
    public void rm(String path, boolean dir) throws Exception {
        if (dir) ch.rmdir(path);
        else ch.rm(path);
    }

    @Override
    public void mv(String from, String to) throws Exception {
        ch.rename(from, to);
    }

    @Override
    public void close() {
        try {
            if (ch != null) ch.disconnect();
        } catch (Exception ignored) {
        }
        try {
            if (session != null) session.disconnect();
        } catch (Exception ignored) {
        }
    }
}
