/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.GestureDetector;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

/**
 * 内置查看器。图片能缩放、能左右翻同一文件夹里的下一张；文本按等宽字体显示。
 *
 * 有了它，点开一张照片不用跳出应用，也不用先把它交给别的 App ——
 * 这是手机自带的文件管理器最常用的一步，别处做不好就没人愿意用。
 */
public class ViewerActivity extends Activity {

    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final long MAX_TEXT = 2L * 1024 * 1024;

    static final String EXTRA_PATH = "path";

    private final Handler ui = new Handler(Looper.getMainLooper());

    private File file;
    private boolean imageMode;
    private ArrayList<File> siblings = new ArrayList<File>();
    private int index;

    private ImageView pic;
    private Matrix matrix = new Matrix();
    private float scale = 1f;
    private ScaleGestureDetector pinch;
    private GestureDetector gestures;
    private TextView tvTitle, tvSub;

    private static final String[] TEXT_EXT = {
            "txt", "md", "log", "json", "xml", "csv", "ini", "conf", "cfg", "properties",
            "yml", "yaml", "html", "htm", "css", "js", "java", "kt", "py", "sh", "bat",
            "c", "h", "cpp", "go", "rs", "sql", "srt", "ass", "vtt", "toml", "gradle"};

    /** 能被这里打开的就自己开，开不了的交回调用方。 */
    public static boolean open(Activity a, File f) {
        if (f == null || !f.isFile()) return false;
        boolean img = Ui.isImage(f.getName());
        boolean txt = isText(f.getName());
        if (!img && !txt) return false;
        Intent i = new Intent(a, ViewerActivity.class);
        i.putExtra(EXTRA_PATH, f.getAbsolutePath());
        a.startActivity(i);
        return true;
    }

    public static boolean isText(String name) {
        String e = Ui.extOf(name);
        for (String s : TEXT_EXT) if (s.equals(e)) return true;
        return false;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        L.load(this);
        Ui.wakeForTest(this, getIntent());
        Ui.applyTheme(this);
        Ui.init(this);
        String p = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_PATH);
        file = p == null ? null : new File(p);
        if (file == null || !file.exists()) {
            toast(L.t("文件不在了", "File is gone"));
            finish();
            return;
        }
        imageMode = Ui.isImage(file.getName());
        if (imageMode) {
            collectSiblings();
            buildImage();
        } else {
            buildText();
        }
    }

    private void collectSiblings() {
        File dir = file.getParentFile();
        File[] fs = dir == null ? null : dir.listFiles();
        siblings = new ArrayList<File>();
        if (fs != null) {
            for (File f : fs) if (f.isFile() && Ui.isImage(f.getName())) siblings.add(f);
        }
        java.util.Collections.sort(siblings, new java.util.Comparator<File>() {
            public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        if (siblings.isEmpty()) siblings.add(file);
        for (int i = 0; i < siblings.size(); i++) {
            if (siblings.get(i).getAbsolutePath().equals(file.getAbsolutePath())) { index = i; break; }
        }
    }

    // ------------------------------------------------------------ 图片

    private void buildImage() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        pic = new ImageView(this);
        pic.setLayoutParams(new FrameLayout.LayoutParams(MP, MP));
        pic.setScaleType(ImageView.ScaleType.MATRIX);
        root.addView(pic);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xB3000000);
        bar.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(MP, WC);
        blp.gravity = Gravity.TOP;
        bar.setLayoutParams(blp);

        ImageView back = new ImageView(this);
        int s = Ui.dp(this, 44);
        back.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        back.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        back.setImageBitmap(Ui.glyph(this, "back", 0xFFFFFFFF));
        int pad = Ui.dp(this, 10);
        back.setPadding(pad, pad, pad, pad);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        bar.addView(back);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WC, 1f);
        clp.leftMargin = Ui.dp(this, 6);
        col.setLayoutParams(clp);

        tvTitle = new TextView(this);
        tvTitle.setTextSize(15f);
        tvTitle.setTextColor(0xFFFFFFFF);
        tvTitle.setSingleLine(true);
        tvTitle.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        col.addView(tvTitle);

        tvSub = new TextView(this);
        tvSub.setTextSize(11f);
        tvSub.setTextColor(0xFFB9C0CC);
        tvSub.setSingleLine(true);
        col.addView(tvSub);
        bar.addView(col);

        TextView share = new TextView(this);
        share.setText(L.t("打开方式", "Open with"));
        share.setTextSize(13f);
        share.setTextColor(0xFFFFFFFF);
        share.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { handoff(); }
        });
        bar.addView(share);
        root.addView(bar);

        setContentView(root);

        gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            public boolean onDown(MotionEvent e) { return true; }

            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (scale > 1.06f) return false;
                if (vx < -900) { step(1); return true; }
                if (vx > 900) { step(-1); return true; }
                return false;
            }

            public boolean onDoubleTap(MotionEvent e) {
                float target = scale > 1.06f ? 1f : 2.5f;
                float k = target / scale;
                matrix.postScale(k, k, e.getX(), e.getY());
                scale = target;
                if (scale == 1f) fitMatrix();
                pic.setImageMatrix(matrix);
                return true;
            }
        });

        pinch = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            public boolean onScale(ScaleGestureDetector d) {
                float k = d.getScaleFactor();
                scale *= k;
                if (scale < 1f) scale = 1f;
                if (scale > 6f) scale = 6f;
                matrix.postScale(k, k, d.getFocusX(), d.getFocusY());
                pic.setImageMatrix(matrix);
                return true;
            }
        });

        pic.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                pinch.onTouchEvent(e);
                gestures.onTouchEvent(e);
                return true;
            }
        });

        show();
    }

    private void step(int d) {
        if (siblings.size() < 2) return;
        int n = index + d;
        if (n < 0 || n >= siblings.size()) {
            toast(d > 0 ? L.t("已经是最后一张", "That's the last one")
                    : L.t("已经是第一张", "That's the first one"));
            return;
        }
        index = n;
        file = siblings.get(n);
        show();
    }

    private void show() {
        tvTitle.setText(file.getName());
        Bitmap bm = decode();
        if (bm == null) {
            toast(L.t("这张图打不开，可能格式不支持", "Can't decode this image"));
            return;
        }
        pic.setImageBitmap(bm);
        scale = 1f;
        fitMatrix();
        pic.setImageMatrix(matrix);
        tvSub.setText((index + 1) + " / " + siblings.size()
                + "  ·  " + bm.getWidth() + "×" + bm.getHeight()
                + "  ·  " + Ui.size(file.length()));
    }

    private void fitMatrix() {
        matrix.reset();
        int vw = getResources().getDisplayMetrics().widthPixels;
        int vh = getResources().getDisplayMetrics().heightPixels;
        android.graphics.drawable.Drawable d = pic.getDrawable();
        if (d == null) return;
        float iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
        if (iw <= 0 || ih <= 0) return;
        float k = Math.min(vw / iw, vh / ih);
        matrix.setScale(k, k);
        matrix.postTranslate((vw - iw * k) / 2f, (vh - ih * k) / 2f);
    }

    /** 按屏幕大小降采样解码。直接读原图遇到 4000×3000 的会直接 OOM。 */
    private Bitmap decode() {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), o);
            int vw = getResources().getDisplayMetrics().widthPixels;
            int vh = getResources().getDisplayMetrics().heightPixels;
            int sample = 1;
            while (o.outWidth / (sample * 2) >= vw && o.outHeight / (sample * 2) >= vh) sample *= 2;

            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            o2.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bm = BitmapFactory.decodeFile(file.getAbsolutePath(), o2);
            int deg = rotation();
            if (bm != null && deg != 0) {
                Matrix m = new Matrix();
                m.postRotate(deg);
                bm = Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true);
            }
            return bm;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 手机拍的竖图常带旋转标记，不按它转的话躺着显示。 */
    private int rotation() {
        try {
            android.media.ExifInterface ex =
                    new android.media.ExifInterface(file.getAbsolutePath());
            int o = ex.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
            if (o == 6) return 90;
            if (o == 3) return 180;
            if (o == 8) return 270;
        } catch (Throwable ignored) { }
        return 0;
    }

    // ------------------------------------------------------------ 文本

    private void buildText() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.BG2);
        bar.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));

        ImageView back = new ImageView(this);
        int s = Ui.dp(this, 44);
        back.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        back.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        back.setImageBitmap(Ui.glyph(this, "back", Ui.INK));
        int pad = Ui.dp(this, 10);
        back.setPadding(pad, pad, pad, pad);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        bar.addView(back);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WC, 1f);
        clp.leftMargin = Ui.dp(this, 6);
        col.setLayoutParams(clp);

        tvTitle = new TextView(this);
        tvTitle.setText(file.getName());
        tvTitle.setTextSize(16f);
        tvTitle.setTextColor(Ui.INK);
        tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvTitle.setSingleLine(true);
        tvTitle.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        col.addView(tvTitle);

        tvSub = new TextView(this);
        tvSub.setTextSize(11f);
        tvSub.setTextColor(Ui.DIM);
        col.addView(tvSub);
        bar.addView(col);

        TextView more = new TextView(this);
        more.setText(L.t("复制全部", "Copy all"));
        more.setTextSize(13f);
        more.setTextColor(Ui.ACCENT);
        more.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        bar.addView(more);

        TextView hand = new TextView(this);
        hand.setText(L.t("其他", "Other"));
        hand.setTextSize(13f);
        hand.setTextColor(Ui.SUB);
        hand.setPadding(Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        hand.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { handoff(); }
        });
        bar.addView(hand);
        bar.addView(Ui.langPill(this));

        root.addView(bar);
        root.addView(hairline());

        final TextView text = new TextView(this);
        text.setTextSize(13f);
        text.setTextColor(Ui.INK);
        text.setTypeface(Typeface.MONOSPACE);
        text.setTextIsSelectable(true);
        text.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 24));

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setLayoutParams(new LinearLayout.LayoutParams(MP, 0, 1f));
        ScrollView vs = new ScrollView(this);
        vs.setFillViewport(true);
        vs.addView(text, new ScrollView.LayoutParams(WC, WC));
        hs.addView(vs, new FrameLayout.LayoutParams(WC, MP));
        root.addView(hs);

        setContentView(root);

        final String[] body = readText();
        text.setText(body[0]);
        tvSub.setText(body[2]);
        more.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                android.content.ClipboardManager cm =
                        (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText(file.getName(), body[0]));
                toast(L.t("已复制全部内容", "Copied everything"));
            }
        });
        if (body[1] != null) {
            Ui.dlg(this)
                    .setTitle(L.t("文件太大", "Large file"))
                    .setMessage(body[1])
                    .setPositiveButton(L.t("好", "OK"), null)
                    .show();
        }
    }

    /** 返回 {正文, 提示或 null, 副标题}。先按 UTF-8 严格解，失败再按 GBK。 */
    private String[] readText() {
        long len = file.length();
        try {
            int n = (int) Math.min(len, MAX_TEXT);
            byte[] buf = new byte[n];
            FileInputStream in = new FileInputStream(file);
            try {
                int got = 0;
                while (got < n) {
                    int k = in.read(buf, got, n - got);
                    if (k <= 0) break;
                    got += k;
                }
                if (got < n) buf = Arrays.copyOf(buf, got);
            } finally {
                try { in.close(); } catch (Exception ignored) { }
            }

            String s = null;
            String enc = "UTF-8";
            CharsetDecoder dec = Charset.forName("UTF-8").newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            try {
                CharBuffer cb = dec.decode(ByteBuffer.wrap(buf));
                s = cb.toString();
            } catch (CharacterCodingException e) {
                enc = "GBK";
                try {
                    s = new String(buf, Charset.forName("GBK"));
                } catch (Throwable t2) {
                    s = new String(buf, Charset.forName("ISO-8859-1"));
                    enc = "ISO-8859-1";
                }
            }
            if (s.length() > 0 && s.charAt(0) == '\uFEFF') s = s.substring(1);

            String tip = len > MAX_TEXT
                    ? L.t("只显示了前 2 MB。要看全部，用其他应用打开。",
                        "Only the first 2 MB is shown. Use another app to see the whole file.")
                    : null;
            String meta = enc + "  ·  " + Ui.size(len)
                    + "  ·  " + s.split("\n", -1).length + L.t(" 行", " lines");
            return new String[]{s, tip, meta};
        } catch (Throwable t) {
            return new String[]{L.t("读不出来：", "Can't read: ") + t.getMessage(), null,
                    Ui.size(len)};
        }
    }

    // ------------------------------------------------------------ 小件

    private void handoff() {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(FileBridge.uriFor(file), FileOp.mime(Ui.extOf(file.getName())));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (Throwable t) {
            toast(L.t("系统里没有能打开它的应用", "No app on this device can open it"));
        }
    }

    private View hairline() {
        View v = new View(this);
        v.setBackgroundColor(Ui.LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(MP, Math.max(1, Ui.dp(this, 0.7f))));
        return v;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
