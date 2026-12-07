/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * 把本地文件递给别的 App（分享、用别的程序打开）。
 * framework 里没有 FileProvider —— 那是 androidx 的东西，手工构建链不带它，
 * 所以自己写一个最小的：只实现 openFile，别的都空着。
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

    public static Uri uriFor(File f) {
        String p = f.getAbsolutePath();
        return Uri.parse("content://" + AUTH + "/" + Uri.encode(p, "/"));
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
