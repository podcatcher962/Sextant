/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 行布局全部代码拼，省掉一套 layout 资源；图标按扩展名缓存。
 *
 * 图片和视频另有缩略图：先出扩展名色块，解码好在后台回来再换上去。
 * 图片走 BitmapFactory 降采样，视频用 MediaMetadataRetriever 取第 1 秒那一帧
 * （取第 0 帧常常是黑场）。解码走两个线程的池子，内存里最多留 120 张，
 * 同时落一份 JPEG 到 cacheDir/thumbs —— 退出程序再进同一个目录不用重解。
 */
public class EntryAdapter extends BaseAdapter {

    private static final int THUMB_PX = 160;
    private static final int THUMB_KEEP = 120;
    /** 落盘缓存最多留多少张，超了按最旧的删。 */
    private static final int DISK_KEEP = 400;

    private final Context ctx;
    private final ArrayList<Entry> data = new ArrayList<Entry>();
    private final HashSet<String> sel = new HashSet<String>();
    private boolean selecting;
    private final HashMap<String, Bitmap> iconCache = new HashMap<String, Bitmap>();
    private final HashMap<String, Bitmap> checkCache = new HashMap<String, Bitmap>();

    private final LinkedHashMap<String, Bitmap> thumbs =
            new LinkedHashMap<String, Bitmap>(64, 0.75f, true) {
                protected boolean removeEldestEntry(Map.Entry<String, Bitmap> e) {
                    return size() > THUMB_KEEP;
                }
            };
    private final HashSet<String> pending = new HashSet<String>();
    /** 已收藏的路径，用来在第二行开头画一颗星。由主界面统一喂进来。 */
    private final HashSet<String> favs = new HashSet<String>();
    private static final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler ui = new Handler(Looper.getMainLooper());
    /** 缩略图落盘目录，拿不到（存储满、被系统清）就只用内存缓存。 */
    private final File diskDir;
    private int savedCount;

    public EntryAdapter(Context c) {
        this.ctx = c;
        File d = new File(c.getCacheDir(), "thumbs");
        if (!d.isDirectory()) d.mkdirs();
        this.diskDir = d.isDirectory() ? d : null;
        // 每次建适配器顺手清一遍旧的，不用等攒满才发现
        trimDisk();
    }

    public void setData(List<Entry> list) {
        data.clear();
        if (list != null) data.addAll(list);
        notifyDataSetChanged();
    }

    public void setSelection(HashSet<String> s, boolean on) {
        sel.clear();
        if (s != null) sel.addAll(s);
        selecting = on;
        notifyDataSetChanged();
    }

    /** 收藏集合变了就重画，列表里已收藏的那几行会多一颗星。 */
    public void setFavs(java.util.Set<String> s) {
        favs.clear();
        if (s != null) favs.addAll(s);
    }

    @Override public int getCount() { return data.size(); }
    @Override public Entry getItem(int i) { return data.get(i); }
    @Override public long getItemId(int i) { return i; }

    @Override
    public View getView(int pos, View reuse, ViewGroup parent) {
        Row row;
        if (reuse == null) {
            row = build();
        } else {
            row = (Row) reuse;
        }
        Entry e = data.get(pos);

        if (!e.dir && (Ui.isImage(e.name) || Ui.isVideo(e.name))) {
            Bitmap t = thumbs.get(e.path());
            if (t != null) {
                row.icon.setImageBitmap(t);
            } else {
                row.icon.setImageBitmap(iconFor(e));
                requestThumb(e);
            }
        } else {
            row.icon.setImageBitmap(iconFor(e));
        }
        row.name.setText(e.name);

        String meta;
        if (e.dir) {
            meta = L.t("文件夹", "Folder");
            if (e.count >= 0) {
                meta = meta + " · " + L.t(e.count + " 项", e.count + " items");
            }
        } else {
            String ext = Ui.extOf(e.name);
            meta = Ui.size(e.size);
            if (ext.length() > 0) meta = ext.toUpperCase() + " · " + meta;
        }
        String when = Ui.when(e.mtime);
        if (when.length() > 0) meta = meta + " · " + when;
        // 搜索结果把位置放最前，比大小和时间有用
        if (e.sub != null && e.sub.length() > 0) meta = e.sub + "  ·  " + meta;
        if (favs.contains(e.path())) meta = "★  " + meta;
        row.meta.setText(meta);

        if (selecting) {
            row.check.setVisibility(View.VISIBLE);
            row.check.setImageBitmap(checkFor(sel.contains(e.path())));
            row.setBackgroundColor(sel.contains(e.path()) ? Ui.ACCENT_BG : 0x00000000);
        } else {
            row.check.setVisibility(View.GONE);
            row.setBackgroundColor(0x00000000);
        }
        return row;
    }

    private void requestThumb(final Entry e) {
        final String p = e.path();
        if (p == null || pending.contains(p)) return;
        pending.add(p);
        final boolean video = Ui.isVideo(e.name);
        final long mtime = e.mtime;
        final long size = e.size;
        pool.execute(new Runnable() {
            public void run() {
                Bitmap bm = null;
                File disk = diskFile(p, mtime, size);
                // 先看上次留下的那张，命中就不用再解
                if (disk != null && disk.isFile() && disk.length() > 0) {
                    try {
                        bm = BitmapFactory.decodeFile(disk.getAbsolutePath());
                    } catch (Throwable t) {
                        bm = null;
                    }
                    if (bm == null) disk.delete();   // 文件坏了，删掉重来
                    else android.util.Log.d("SextantThumb", "命中 " + disk.getName());
                }
                if (bm == null) {
                    try {
                        bm = video ? videoFrame(p) : decode(p);
                    } catch (Throwable t) {
                        bm = null;
                    }
                    if (bm != null) saveDisk(bm, disk);
                }
                final Bitmap got = bm;
                if (got != null) {
                    ui.post(new Runnable() {
                        public void run() {
                            thumbs.put(p, got);
                            pending.remove(p);
                            notifyDataSetChanged();
                        }
                    });
                } else {
                    pending.remove(p);
                }
            }
        });
    }

    /** 按目标边长做降采样解码，别把 4000×3000 的原图整个读进内存。 */
    private static Bitmap decode(String path) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        int s = 1;
        while (o.outWidth / (s * 2) >= THUMB_PX && o.outHeight / (s * 2) >= THUMB_PX) s *= 2;
        o.inJustDecodeBounds = false;
        o.inSampleSize = s;
        return BitmapFactory.decodeFile(path, o);
    }

    /**
     * 视频取一帧当封面。取第 1 秒：第 0 帧很多片子是黑场或台标，
     * 有的格式干脆解不出来，那就退回第 0 帧，再不行就算了，还是给图标。
     */
    private static Bitmap videoFrame(String path) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(path);
            Bitmap b = r.getFrameAtTime(1000000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (b == null) b = r.getFrameAtTime(0);
            if (b == null) return null;
            int w = b.getWidth(), h = b.getHeight();
            if (w <= 0 || h <= 0) return b;
            float k = THUMB_PX / (float) Math.min(w, h);
            if (k < 1f) {
                Bitmap s = Bitmap.createScaledBitmap(b,
                        Math.max(1, (int) (w * k)), Math.max(1, (int) (h * k)), true);
                if (s != b) b.recycle();
                b = s;
            }
            return b;
        } finally {
            try { r.release(); } catch (Throwable ig) { /* 忽略 */ }
        }
    }

    /** 缓存文件名带上修改时间和大小：文件被替换过就会重算，不会拿到旧封面。 */
    private File diskFile(String path, long mtime, long size) {
        if (diskDir == null) return null;
        return new File(diskDir, md5(path + "|" + mtime + "|" + size) + ".jpg");
    }

    private void saveDisk(Bitmap bm, File to) {
        if (to == null) return;
        FileOutputStream fo = null;
        try {
            fo = new FileOutputStream(to);
            bm.compress(Bitmap.CompressFormat.JPEG, 82, fo);
            fo.flush();
            android.util.Log.d("SextantThumb", "写盘 " + to.getName() + " " + to.length() + "B");
        } catch (Throwable t) {
            try { to.delete(); } catch (Throwable ig) { /* 忽略 */ }
        } finally {
            if (fo != null) { try { fo.close(); } catch (Throwable ig) { /* 忽略 */ } }
        }
        if (++savedCount % 40 == 0) trimDisk();
    }

    /** 落盘缓存留太多会占空间，超了就按最后修改时间删掉最旧的一批。 */
    private void trimDisk() {
        File d = diskDir;
        if (d == null) return;
        File[] fs = d.listFiles();
        if (fs == null || fs.length <= DISK_KEEP) return;
        java.util.Arrays.sort(fs, new java.util.Comparator<File>() {
            public int compare(File a, File b) {
                return Long.compare(a.lastModified(), b.lastModified());
            }
        });
        int drop = fs.length - DISK_KEEP + DISK_KEEP / 4;
        for (int i = 0; i < drop && i < fs.length; i++) fs[i].delete();
    }

    private static String md5(String s) {
        char[] hex = "0123456789abcdef".toCharArray();
        try {
            MessageDigest d = MessageDigest.getInstance("MD5");
            byte[] b = d.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder(b.length * 2);
            for (int i = 0; i < b.length; i++) {
                sb.append(hex[(b[i] >> 4) & 0xF]).append(hex[b[i] & 0xF]);
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    private Bitmap iconFor(Entry e) {
        String key = e.dir ? "\u0000dir" : Ui.extOf(e.name);
        Bitmap b = iconCache.get(key);
        if (b == null) {
            b = Ui.icon(ctx, e.name, e.dir);
            iconCache.put(key, b);
        }
        return b;
    }

    private Bitmap checkFor(boolean on) {
        String key = on ? "1" : "0";
        Bitmap b = checkCache.get(key);
        if (b == null) {
            b = Ui.check(ctx, on);
            checkCache.put(key, b);
        }
        return b;
    }

    private Row build() {
        Row r = new Row(ctx);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        int padH = Ui.dp(ctx, 16), padV = Ui.dp(ctx, 11);
        r.setPadding(padH, padV, padH, padV);
        r.setLayoutParams(new AbsListView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        r.setMinimumHeight(Ui.dp(ctx, 64));

        ImageView ic = new ImageView(ctx);
        int isz = Ui.dp(ctx, 40);
        ic.setLayoutParams(new LinearLayout.LayoutParams(isz, isz));
        ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
        r.addView(ic);

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = Ui.dp(ctx, 14);
        col.setLayoutParams(clp);

        TextView name = new TextView(ctx);
        name.setTextSize(16f);
        name.setTextColor(Ui.INK);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        col.addView(name);

        TextView meta = new TextView(ctx);
        meta.setTextSize(12f);
        meta.setTextColor(Ui.SUB);
        meta.setSingleLine(true);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = Ui.dp(ctx, 3);
        meta.setLayoutParams(mlp);
        col.addView(meta);

        r.addView(col);

        ImageView ck = new ImageView(ctx);
        int csz = Ui.dp(ctx, 22);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(csz, csz);
        klp.leftMargin = Ui.dp(ctx, 10);
        ck.setLayoutParams(klp);
        ck.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ck.setVisibility(View.GONE);
        r.addView(ck);

        r.icon = ic;
        r.name = name;
        r.meta = meta;
        r.check = ck;
        return r;
    }

    /** 行本身就是 View：直接继承 LinearLayout，省一层包装。 */
    static class Row extends LinearLayout {
        ImageView icon;
        TextView name;
        TextView meta;
        ImageView check;

        Row(Context c) {
            super(c);
        }
    }
}
