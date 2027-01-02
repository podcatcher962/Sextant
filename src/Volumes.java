/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.content.Context;
import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;

/**
 * 存储卷。手机上有两种「根」：内部存储（/storage/emulated/0），和插了卡才有的
 * 外置存储（SD 卡，/storage/XXXX-XXXX）。1.8.3 之前应用只认内部存储这一个根，
 * 卡插着也进不去；现在按卷来：卷根上能互相切。
 *
 * 外置卷的发现走 getExternalFilesDirs：它返回应用在各卷上的专属目录
 * （/storage/XXXX-XXXX/Android/data/包名/files），把 /Android 后面截掉就是卷根。
 * 不去列 /storage —— 很多机器上那个目录对应用是 --x（能进不能列），listFiles 是 null；
 * 也不用 StorageVolume.getDirectory()，那是 API 30 才有的。
 */
public final class Volumes {

    private Volumes() {}

    /** 内部存储根。 */
    public static File internal() {
        return Environment.getExternalStorageDirectory();
    }

    /** 外置卷根（SD 卡）。没插卡就是空表。 */
    public static ArrayList<File> external(Context c) {
        ArrayList<File> out = new ArrayList<File>();
        if (c == null) return out;
        File[] dirs = null;
        try {
            dirs = c.getExternalFilesDirs(null);
        } catch (Throwable t) {
            // 个别 ROM 这里会抛，当没有卡处理
        }
        if (dirs != null) {
            for (int i = 0; i < dirs.length; i++) {
                File d = dirs[i];
                if (d == null) continue;
                String p = d.getAbsolutePath();
                int k = p.indexOf("/Android/");
                if (k > 0) p = p.substring(0, k);
                if (p.length() == 0 || p.startsWith("/storage/emulated/")) continue;
                File root = new File(p);
                boolean ok = false;
                try {
                    ok = root.isDirectory() && root.canRead();
                } catch (Throwable t) { }
                if (!ok) continue;
                boolean dup = false;
                for (int j = 0; j < out.size(); j++) {
                    if (out.get(j).getAbsolutePath().equals(p)) dup = true;
                }
                if (!dup) out.add(root);
            }
        }
        Collections.sort(out, new Comparator<File>() {
            public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        return out;
    }

    /** 按路径认外置卡根：/storage/XXXX-XXXX（/storage 的直接子目录，且不是 emulated/self）。 */
    public static boolean isExternalRoot(File f) {
        if (f == null) return false;
        return isExternalVol(f.getAbsolutePath());
    }

    private static boolean isExternalVol(String p) {
        if (p == null || !p.startsWith("/storage/")) return false;
        String rest = p.substring("/storage/".length());
        if (rest.length() == 0 || rest.indexOf('/') >= 0) return false;
        return !rest.equals("emulated") && !rest.equals("self") && !rest.equals("sdcard");
    }

    /** d 属于哪个卷：内部存储根、外置卡根；都不沾边返回 null。 */
    public static File rootOf(File d) {
        if (d == null) return null;
        String p = d.getAbsolutePath();
        String ip = internal().getAbsolutePath();
        if (p.equals(ip) || p.startsWith(ip + "/")) return internal();
        if (p.startsWith("/storage/")) {
            String rest = p.substring("/storage/".length());
            int sl = rest.indexOf('/');
            String vol = sl >= 0 ? rest.substring(0, sl) : rest;
            if (isExternalVol("/storage/" + vol)) return new File("/storage/" + vol);
        }
        return null;
    }

    /** 本身是不是某个卷的根。 */
    public static boolean isRoot(File d) {
        if (d == null) return false;
        String p = d.getAbsolutePath();
        if (p.equals(internal().getAbsolutePath())) return true;
        if (!isExternalRoot(d)) return false;
        File r = rootOf(d);
        return r != null && r.getAbsolutePath().equals(p);
    }

    /** 卷根的显示名：「内部存储」/「SD 卡 4013-9F87」。 */
    public static String label(File root) {
        if (root == null) return "";
        if (root.getAbsolutePath().equals(internal().getAbsolutePath())) {
            return L.t("内部存储", "Internal storage");
        }
        if (isExternalRoot(root)) return L.t("SD 卡 ", "SD card ") + root.getName();
        return root.getName();
    }
}
