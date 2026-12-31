/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.Size;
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
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 行布局全部代码拼，省掉一套 layout 资源；图标按扩展名缓存。
 *
 * 图片和视频另有缩略图：先出扩展名色块，解码好在后台回来再换上去。
 * 图片走 BitmapFactory 降采样，视频用 MediaMetadataRetriever 取一帧。
 * 取帧不是死取第 1 秒：电影、剧集片头常常是几秒黑场，按最近关键帧取到的
 * 就是一张黑图，看着像没有缩略图 —— 所以取到黑帧/纯色帧就往后跳关键帧再试，
 * 自己解不出来再问系统媒体库要一张。解码走 3 个线程的后进先出池子（正看着的
 * 那几行先出图），内存里最多留 120 张，同时落一份 JPEG 到 cacheDir/thumbs。
 */
public class EntryAdapter extends BaseAdapter {

    private static final int THUMB_PX = 160;
    private static final int THUMB_KEEP = 120;
    /** 落盘缓存最多留多少张，超了按最旧的删。 */
    private static final int DISK_KEEP = 400;
    /** 解码线程数。 */
    private static final int POOL_N = 3;
    /** 解不出来的文件隔多久才再试一次，免得一张坏文件反复占着线程。 */
    private static final long RETRY_MS = 30000L;

    /** 后进先出的线程池：用户正盯着的那几行先出图，滚过去的旧请求排在后面。 */
    private static final class LifoPool extends ThreadPoolExecutor {
        LifoPool(int n) {
            super(n, n, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingDeque<Runnable>());
        }

        @Override
        public void execute(Runnable r) {
            if (r == null) throw new NullPointerException();
            if (getPoolSize() >= getMaximumPoolSize()) {
                if (((LinkedBlockingDeque<Runnable>) getQueue()).offerFirst(r)) return;
            }
            super.execute(r);
        }
    }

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
    /** 解不出来的路径 → 失败时刻。只在主线程碰。 */
    private final HashMap<String, Long> failed = new HashMap<String, Long>();
    /** 已收藏的路径，用来在第二行开头画一颗星。由主界面统一喂进来。 */
    private final HashSet<String> favs = new HashSet<String>();
    private static final ExecutorService pool = new LifoPool(POOL_N);
    private final Handler ui = new Handler(Looper.getMainLooper());
    /** 缩略图落盘目录，拿不到（存储满、被系统清）就只用内存缓存。 */
    private final File diskDir;
    private int savedCount;

    public EntryAdapter(Context c) {
        this.ctx = c;
        // 1.8.2 起缩略图改存 thumbs2：旧缓存里混着「片头黑帧当封面」的图，
        // 键里只有路径+时间+大小，沿用的话黑封面永远换不掉。旧目录顺手清掉。
        File d = new File(c.getCacheDir(), "thumbs2");
        if (!d.isDirectory()) d.mkdirs();
        this.diskDir = d.isDirectory() ? d : null;
        File old = new File(c.getCacheDir(), "thumbs");
        if (old.isDirectory()) {
            File[] ofs = old.listFiles();
            if (ofs != null) for (File f : ofs) f.delete();
            old.delete();
        }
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
        if (thumbs.containsKey(p)) return;
        Long bad = failed.get(p);
        if (bad != null && SystemClock.uptimeMillis() - bad < RETRY_MS) return;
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
                        if (bm == null && video) bm = sysThumb(p);
                        if (bm != null) saveDisk(bm, disk);
                    } catch (Throwable t) {
                        bm = null;
                    }
                }
                final Bitmap got = bm;
                // 不管成没成都回主线程改 pending/failed：那两个集合不跨线程用
                ui.post(new Runnable() {
                    public void run() {
                        pending.remove(p);
                        if (got != null) {
                            failed.remove(p);
                            thumbs.put(p, got);
                            notifyDataSetChanged();
                        } else {
                            if (failed.size() > 400) failed.clear();
                            failed.put(p, SystemClock.uptimeMillis());
                        }
                    }
                });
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
     * 视频取一帧当封面。优先找片名卡：片头（或片长前三分之一）里第一个
     * 「不是黑场、而且过 0.8 秒还几乎没变」的画面 —— 电影、剧集的片名/字幕卡
     * 都是静止几秒的，正片画面一直在动。用精确帧（CLOSEST）而不是关键帧：
     * 关键帧间隔常有 5–10 秒，片名卡未必落在关键帧上，按关键帧取会拿到
     * 前面黑场里的帧，一张全黑的图，看着就像没有缩略图。
     * 找不到片名卡（直接进正片、镜头一直在动）就退一步：取片头第一张
     * 不是黑场的帧；整段都黑就退回第 1 秒那张。
     */
    private Bitmap videoFrame(String path) {
        long t0 = SystemClock.uptimeMillis();
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(path);
            long durMs = 0;
            try {
                String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (d != null) durMs = Long.parseLong(d.trim());
            } catch (Throwable ig) { /* 拿不到时长就按固定几个点试 */ }
            Bitmap[] carry = new Bitmap[2];     // [0] 第一张看得清的画面，[1] 第一张很暗的淡入帧
            Bitmap card = titleCard(r, durMs, carry);
            Bitmap res = card != null ? card : (carry[0] != null ? carry[0] : carry[1]);
            if (res == null) res = fallbackFrame(r, durMs);
            android.util.Log.d("SextantThumb", "取帧 " + new File(path).getName()
                    + " " + (SystemClock.uptimeMillis() - t0) + "ms"
                    + (card != null ? " 片名卡" : " 画面")
                    + (res == null ? " 无" : ""));
            return res == null ? null : shrink(res);
        } catch (Throwable t) {
            return null;
        } finally {
            try { r.release(); } catch (Throwable ig) { /* 忽略 */ }
        }
    }

    /** 片头候选时间点（毫秒）：前 40 秒密一点，之后疏一点。 */
    private static final long[] HEAD_PTS = {2000, 4000, 6000, 8000, 11000, 15000, 20000, 26000, 33000, 42000, 54000, 70000, 90000};
    /** 关键帧没踩中时，再按精确帧试的几个点。 */
    private static final long[] HEAD_PROBE = {5000, 12000, 24000, 42000};

    /**
     * 找片名卡。找到了直接返回那一帧；没找到返回 null，顺带把「第一张看得清的画面」
     * 放进 carry[0] 当保底。分两遍：
     *   第一遍按关键帧取（一帧几十毫秒），外圈是单色（calm）又非黑的才细看——
     *   过 0.8 秒再取一帧，几乎没变（still）就认定是片名卡/字幕卡；
     *   第二遍按精确帧试几个点：片名卡未必落在关键帧上（关键帧间隔常有几秒）。
     */
    private static Bitmap titleCard(MediaMetadataRetriever r, long durMs, Bitmap[] carry) {
        long limit = durMs > 0 ? Math.min(durMs, 180000L) : 180000L;
        for (int i = 0; i < HEAD_PTS.length; i++) {
            long t = HEAD_PTS[i];
            if (t >= limit) break;
            Bitmap a = grab(r, t * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (a == null || blank(a)) continue;
            if (calm(a)) {
                Bitmap p = grab(r, t * 1000L, MediaMetadataRetriever.OPTION_CLOSEST);
                if (p != null && !blank(p) && calm(p)) {
                    Bitmap q = grab(r, (t + 800) * 1000L, MediaMetadataRetriever.OPTION_CLOSEST);
                    if (q != null && !blank(q) && still(p, q)) return p;
                    keep(carry, p);
                    continue;
                }
            }
            keep(carry, a);
        }
        for (int i = 0; i < HEAD_PROBE.length; i++) {
            long t = HEAD_PROBE[i];
            if (t >= limit) break;
            Bitmap p = grab(r, t * 1000L, MediaMetadataRetriever.OPTION_CLOSEST);
            if (p == null || blank(p) || !calm(p)) continue;
            Bitmap q = grab(r, (t + 800) * 1000L, MediaMetadataRetriever.OPTION_CLOSEST);
            if (q != null && !blank(q) && still(p, q)) return p;
            keep(carry, p);
        }
        return null;
    }

    /** 记下保底画面：太暗的（淡入中）放 carry[1]，看得清的放 carry[0]。 */
    private static void keep(Bitmap[] carry, Bitmap b) {
        if (lum(b) < 30) {
            if (carry[1] == null) carry[1] = b;
        } else if (carry[0] == null) {
            carry[0] = b;
        }
    }

    /** 外圈是不是单色：片名卡的底通常是黑的、白的或一块纯色。 */
    private static boolean calm(Bitmap b) {
        try {
            int w = b.getWidth(), h = b.getHeight();
            if (w <= 0 || h <= 0) return false;
            int sx = Math.max(1, w / 12), sy = Math.max(1, h / 12);
            int n = 0, sum = 0;
            double sum2 = 0;
            for (int i = 0; i < 12; i++) {
                for (int j = 0; j < 12; j++) {
                    if (i >= 2 && i <= 9 && j >= 2 && j <= 9) continue;   // 只看外圈
                    int px = Math.min(w - 1, i * sx + sx / 2);
                    int py = Math.min(h - 1, j * sy + sy / 2);
                    int l = lumAt(b.getPixel(px, py));
                    sum += l;
                    sum2 += l * l;
                    n++;
                }
            }
            double mean = sum / (double) n;
            double std = Math.sqrt(Math.max(0, sum2 / n - mean * mean));
            return std < 14;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 没找到片名卡时的保底：从片头往后找第一张不是黑场的帧。 */
    private static Bitmap fallbackFrame(MediaMetadataRetriever r, long durMs) {
        long[] pts = {1000, 3000, 6000, 12000, 25000, 50000,
                durMs * 15 / 100, durMs * 35 / 100, durMs * 60 / 100};
        for (int i = 0; i < pts.length; i++) {
            long t = pts[i];
            if (t <= 0 || (durMs > 0 && t >= durMs)) continue;
            Bitmap c = grab(r, t * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (c == null) c = grab(r, t * 1000L, MediaMetadataRetriever.OPTION_CLOSEST);
            if (c != null && !blank(c)) return c;
        }
        // 整段都黑（或全解不出来）：退回第 1 秒那张，总比没有好
        Bitmap f = grab(r, 1000000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        if (f == null) f = grab(r, 0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        return f;
    }

    /** 两帧几乎一样：片名卡、字幕卡是静止的，正片画面一直在动。 */
    private static boolean still(Bitmap a, Bitmap b) {
        try {
            int w = Math.min(a.getWidth(), b.getWidth());
            int h = Math.min(a.getHeight(), b.getHeight());
            if (w <= 0 || h <= 0) return false;
            int sx = Math.max(1, w / 16), sy = Math.max(1, h / 16);
            int n = 0, diff = 0;
            for (int i = 0; i < 16; i++) {
                for (int j = 0; j < 16; j++) {
                    int px = Math.min(w - 1, i * sx + sx / 2);
                    int py = Math.min(h - 1, j * sy + sy / 2);
                    diff += Math.abs(lumAt(a.getPixel(px, py)) - lumAt(b.getPixel(px, py)));
                    n++;
                }
            }
            return diff / (double) n < 6.0;
        } catch (Throwable t) {
            return false;
        }
    }

    private static int lumAt(int c) {
        return (((c >> 16) & 0xFF) * 30 + ((c >> 8) & 0xFF) * 59 + (c & 0xFF) * 11) / 100;
    }

    /** 整帧平均亮度（12×12 抽样）。 */
    private static int lum(Bitmap b) {
        try {
            int w = b.getWidth(), h = b.getHeight();
            if (w <= 0 || h <= 0) return 0;
            int sx = Math.max(1, w / 12), sy = Math.max(1, h / 12);
            int n = 0, sum = 0;
            for (int i = 0; i < 12; i++) {
                for (int j = 0; j < 12; j++) {
                    int px = Math.min(w - 1, i * sx + sx / 2);
                    int py = Math.min(h - 1, j * sy + sy / 2);
                    sum += lumAt(b.getPixel(px, py));
                    n++;
                }
            }
            return sum / n;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 取一帧。API 27+ 直接按目标尺寸解，4K 片也不会把整帧 33 MB 读进内存。 */
    private static Bitmap grab(MediaMetadataRetriever r, long us, int opt) {
        if (Build.VERSION.SDK_INT >= 27) {
            try {
                Bitmap b = r.getScaledFrameAtTime(us, opt, THUMB_PX * 2, THUMB_PX * 2);
                if (b != null) return b;
            } catch (Throwable ig) { /* 退回全尺寸取帧 */ }
        }
        try {
            return r.getFrameAtTime(us, opt);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 短边缩到 THUMB_PX，列表里 40dp 的头像够用，内存也小。 */
    private static Bitmap shrink(Bitmap b) {
        try {
            int w = b.getWidth(), h = b.getHeight();
            if (w <= 0 || h <= 0) return b;
            float k = THUMB_PX / (float) Math.min(w, h);
            if (k >= 1f) return b;
            Bitmap s = Bitmap.createScaledBitmap(b,
                    Math.max(1, (int) (w * k)), Math.max(1, (int) (h * k)), true);
            if (s != b) b.recycle();
            return s;
        } catch (Throwable t) {
            return b;
        }
    }

    /**
     * 是不是黑场/白场这类「看不出内容」的纯色帧。抽 12×12 个点算亮度的
     * 均值和标准差：又暗（或又亮）又没层次才算；夜景、暗调画面层次多，不算。
     */
    private static boolean blank(Bitmap b) {
        try {
            int w = b.getWidth(), h = b.getHeight();
            if (w <= 0 || h <= 0) return true;
            int sx = Math.max(1, w / 12), sy = Math.max(1, h / 12);
            int n = 0, sum = 0;
            double sum2 = 0;
            for (int i = 0; i < 12; i++) {
                for (int j = 0; j < 12; j++) {
                    int px = Math.min(w - 1, i * sx + sx / 2);
                    int py = Math.min(h - 1, j * sy + sy / 2);
                    int c = b.getPixel(px, py);
                    int lum = (((c >> 16) & 0xFF) * 30 + ((c >> 8) & 0xFF) * 59 + (c & 0xFF) * 11) / 100;
                    sum += lum;
                    sum2 += lum * lum;
                    n++;
                }
            }
            double mean = sum / (double) n;
            double std = Math.sqrt(Math.max(0, sum2 / n - mean * mean));
            return (mean < 18 || mean > 242) && std < 9;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 自己解不出来的（少数 HDR / 冷门编码），退一步问系统媒体库要一张。 */
    private Bitmap sysThumb(String path) {
        if (Build.VERSION.SDK_INT < 29) return null;
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Video.Media._ID},
                    MediaStore.Video.Media.DATA + "=?",
                    new String[]{path}, null);
            if (c == null || !c.moveToFirst()) return null;
            long id = c.getLong(0);
            Uri u = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id);
            Bitmap b = (Bitmap) ctx.getContentResolver()
                    .loadThumbnail(u, new Size(THUMB_PX * 2, THUMB_PX * 2), null);
            if (b == null) return null;
            android.util.Log.d("SextantThumb", "系统缩略图 " + new File(path).getName());
            return shrink(b);
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) { try { c.close(); } catch (Throwable ig) { /* 忽略 */ } }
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
