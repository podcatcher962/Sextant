/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.Locale;

/**
 * 把本地文件递给别的 App（分享、用别的程序打开、发到电脑）。
 * framework 里没有 FileProvider —— 那是 androidx 的东西，手工构建链不带它，
 * 所以自己写一个最小的：只实现 openFile 与 query，别的都空着。
 *
 * query 不能永远返回 null：接收方（LanSplice、微信、相册）普遍会先查
 * DISPLAY_NAME / SIZE 来显示文件名和进度。查不到就只能拿 URI 末段当名字，
 * 名字里一旦带中文或空格就变成一串 %E4%B8...；SIZE 拿不到，进度条也画不出来。
 * 这里如实回一行就够了，成本二十行，省掉对方一堆兜底分支。
 */
public class FileBridge extends ContentProvider {

    public static final String AUTH = "cn.lanlan.sextant.files";

    @Override public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String path = uri.getPath();
        if (path == null || path.length() < 2) throw new FileNotFoundException(L.t("空路径", "Empty path"));
        File f = new File(path);
        int flags = ParcelFileDescriptor.MODE_READ_ONLY;
        if (mode != null && mode.contains("w")) {
            flags = ParcelFileDescriptor.MODE_READ_WRITE | ParcelFileDescriptor.MODE_CREATE;
        }
        return ParcelFileDescriptor.open(f, flags);
    }

    /**
     * 把文件路径变成 content:// URI。
     *
     * 注意这里要**去掉路径开头的斜杠**：绝对路径是 /storage/emulated/0/x.jpg，
     * 直接拼成 "content://auth/" + "/storage/..." 会得到双斜杠的
     * content://auth//storage/...，而这跟系统记授权时用的 URI 不是同一个 ——
     * grantUriPermission 记的是双斜杠那份，接收方 openInputStream 用的是被
     * Parcel 规范化过的单斜杠那份，两边对不上，一律判「Permission Denial」。
     * 表现是：点了发送，对方一个文件都读不到。
     */
    public static Uri uriFor(File f) {
        String p = f.getAbsolutePath();
        while (p.startsWith("/")) {
            p = p.substring(1);
        }
        return Uri.parse("content://" + AUTH + "/" + Uri.encode(p, "/"));
    }

    /**
     * 播放器（夜车厢）走的是 openAssetFileDescriptor，不是 openFile。
     *
     * 基类的默认实现会给一个 UNKNOWN_LENGTH 的描述符，MediaPlayer 拿到之后
     * 算不出时长、seek 不了，直接报 Error (-38,0) —— 界面上就是「打不开」
     * 那条生硬的提示。这里把真实字节数一并给出来，它就能正常 prepare。
     */
    @Override
    public AssetFileDescriptor openAssetFile(Uri uri, String mode) throws FileNotFoundException {
        String path = uri == null ? null : uri.getPath();
        if (path == null) throw new FileNotFoundException(L.t("空路径", "Empty path"));
        File f = new File(path);
        if (!f.isFile()) throw new FileNotFoundException(path);
        ParcelFileDescriptor fd = openFile(uri, mode);
        return new AssetFileDescriptor(fd, 0, f.length());
    }

    /**
     * 按后缀给 MIME。返回 null 时系统会当成未知类型，播放器/查看器有的能兜住、
     * 有的直接拒绝，给准确的最省事。
     */
    @Override
    public String getType(Uri u) {
        String path = u == null ? null : u.getPath();
        if (path == null) return null;
        int d = path.lastIndexOf('.');
        if (d < 0 || d + 1 >= path.length()) return null;
        return FileOp.mime(path.substring(d + 1).toLowerCase(Locale.US));
    }

    /**
     * 只回得出两个字段：文件名和字节数。别的列（宽高、拍摄时间）本来也没有，
     * 给了也是空值，不如按调用方点名的列返回，省得它以为有。
     */
    @Override
    public Cursor query(Uri u, String[] proj, String sel, String[] args, String order) {
        String path = u == null ? null : u.getPath();
        if (path == null) return null;
        File f = new File(path);
        if (!f.exists()) return null;
        String[] cols = proj != null ? proj
                : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.isDirectory() ? 0L : f.length();
            else row[i] = null;
        }
        c.addRow(row);
        return c;
    }

    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
