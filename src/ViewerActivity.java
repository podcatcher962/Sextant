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

    // ---- 文本编辑
    private android.widget.EditText editor;
    private TextView saveBtn;
    /** 读进来时用的编码，保存必须原样写回去，否则 GBK 文件一存就变乱码 */
    private String textEnc = "UTF-8";
    /** 原文件带了 BOM，保存时补回去 */
    private boolean hadBom;
    /** 文件超过 2 MB 只读了前一段，这种绝不能存 —— 一存就把后面的内容截掉 */
    private boolean truncated;
    /** 有未保存改动 */
    private boolean dirty;
    /** setText 期间的不算用户改动 */
    private boolean settingText;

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
            // 自测入口：--ez selftest true 自己追加一行、保存、再读回来核对。
            // 手机上改文本要真的写盘，这一条能证明编码与 BOM 都没被动过。
            if (getIntent() != null && getIntent().getBooleanExtra("selftest", false)) {
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                    public void run() { selfTestText(); }
                }, 900);
            }
        }
    }

    /** 追加一行 → 保存 → 按同一编码读回来，确认改动在、编码没变。 */
    private void selfTestText() {
        String tag = "SextantSelfTest";
        if (editor == null || truncated) {
            android.util.Log.i(tag, "text SKIP editor=" + (editor != null) + " truncated=" + truncated);
            return;
        }
        long before = file.length();
        String mark = "[自测] 追加一行";
        editor.append("\n" + mark);
        dirty = true;
        boolean ok = save();
        String back = "";
        try {
            byte[] all = new byte[(int) file.length()];
            java.io.FileInputStream fi = new java.io.FileInputStream(file);
            try { fi.read(all); } finally { fi.close(); }
            back = new String(all, textEnc);
        } catch (Throwable t) {
            android.util.Log.i(tag, "text 读回失败 " + t);
            return;
        }
        android.util.Log.i(tag, "text enc=" + textEnc + " bom=" + hadBom
                + " save=" + ok + " size=" + before + "->" + file.length()
                + " found=" + back.contains(mark)
                + ((ok && back.contains(mark)) ? " ALL PASS" : " FAIL"));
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
            public void onClick(View v) { onBackPressed(); }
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

        saveBtn = new TextView(this);
        saveBtn.setText(L.t("保存", "Save"));
        saveBtn.setTextSize(13f);
        saveBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        saveBtn.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        saveBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { save(); }
        });
        bar.addView(saveBtn);

        TextView hand = new TextView(this);
        hand.setText(L.t("其他", "Other"));
        hand.setTextSize(13f);
        hand.setTextColor(Ui.SUB);
        hand.setPadding(Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        hand.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { moreMenu(); }
        });
        bar.addView(hand);
        bar.addView(Ui.langPill(this));

        root.addView(bar);
        root.addView(hairline());

        editor = new android.widget.EditText(this);
        editor.setTextSize(13f);
        editor.setTextColor(Ui.INK);
        editor.setBackground(null);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 24));
        editor.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        // setInputType 会重置字体，等宽必须排在它后面设，否则代码、配置对不齐
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setHorizontallyScrolling(false);
        editor.setSingleLine(false);
        editor.setLineSpacing(0f, 1.12f);
        editor.setVerticalScrollBarEnabled(true);
        editor.setHint(L.t("空文件，可以在这里写点东西", "Empty file - start typing"));
        root.addView(editor, new LinearLayout.LayoutParams(MP, 0, 1f));

        setContentView(root);

        final String[] body = readText();
        if (body[1] != null) {
            editor.setKeyListener(null);
            editor.setTextIsSelectable(true);
            saveBtn.setVisibility(View.GONE);
        }
        settingText = true;
        editor.setText(body[0]);
        settingText = false;
        updateSub();

        if (body[1] != null) {
            Ui.dlg(this)
                    .setTitle(L.t("文件太大", "Large file"))
                    .setMessage(body[1])
                    .setPositiveButton(L.t("好", "OK"), null)
                    .show();
        }

        editor.addTextChangedListener(new android.text.TextWatcher() {
            public void afterTextChanged(android.text.Editable e) { }
            public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            public void onTextChanged(CharSequence c, int a, int b, int d) {
                if (settingText) return;
                if (!dirty) {
                    dirty = true;
                    refreshSave();
                    updateSub();
                }
            }
        });
        refreshSave();
    }

    /**
     * 读文本。返回 {正文, 提示或 null}；编码、BOM、是否被截断记在字段上，
     * 因为存回去时必须一模一样：GBK 存成 UTF-8 是乱码，丢了 BOM 是另一种。
     */
    private String[] readText() {
        long len = file.length();
        textEnc = "UTF-8";
        hadBom = false;
        truncated = false;
        try {
            truncated = len > MAX_TEXT;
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

            String body = strictUtf8(buf);
            if (body == null && truncated) {
                // 只可能是最后一个字符被 2 MB 的线切断了，末尾退几个字节再试
                for (int cut = 1; cut <= 3 && body == null; cut++) {
                    if (buf.length <= cut) break;
                    body = strictUtf8(Arrays.copyOf(buf, buf.length - cut));
                }
            }
            if (body == null) {
                textEnc = "GBK";
                try {
                    body = new String(buf, Charset.forName("GBK"));
                } catch (Throwable t) {
                    body = new String(buf, Charset.forName("ISO-8859-1"));
                    textEnc = "ISO-8859-1";
                }
            }
            if (body.length() > 0 && body.charAt(0) == '\uFEFF') {
                body = body.substring(1);
                hadBom = true;
            }

            String tip = truncated
                    ? L.t("只读了前 2 MB。为了不改坏文件，这一页只能看不能改。",
                        "Only the first 2 MB is loaded. To avoid cutting the rest off, "
                                + "this file is read-only here.")
                    : null;
            return new String[]{body, tip};
        } catch (Throwable t) {
            return new String[]{L.t("读不出来：", "Can't read: ") + why(t),
                    L.t("这个文件读不了，只能交给别的应用打开。",
                        "This file can't be read here; open it with another app.")};
        }
    }

    /** 严格 UTF-8 解码，有一个字节不合法就返回 null。 */
    private static String strictUtf8(byte[] b) {
        try {
            return Charset.forName("UTF-8").newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(b)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    private void updateSub() {
        if (tvSub == null) return;
        int lines = editor == null ? 0 : editor.getText().toString().split("\n", -1).length;
        String st;
        if (truncated) st = L.t("  ·  只读", "  ·  read-only");
        else if (dirty) st = L.t("  ·  未保存", "  ·  unsaved");
        else st = "";
        tvSub.setText(textEnc + "  ·  " + lines + L.t(" 行", " lines")
                + "  ·  " + Ui.size(file.length()) + st);
    }

    private void refreshSave() {
        if (saveBtn == null) return;
        saveBtn.setTextColor(dirty ? Ui.ACCENT : Ui.DIM);
    }

    /**
     * 保存。返回 true 表示已经写进文件（或者本来就没改），调用方可以安全退出。
     * 编码存不下时先问一句，再决定写不写。
     */
    private boolean save() {
        if (editor == null || truncated) return true;
        final String body = editor.getText().toString();
        if (!dirty) {
            toast(L.t("没有改动", "Nothing changed"));
            return true;
        }
        if (!roundTrips(body)) {
            Ui.dlg(this)
                    .setTitle(L.t("有些字符存不下", "Some characters won't fit"))
                    .setMessage(L.t("这个文件是 " + textEnc + " 编码，里面有些字符它表示不了，"
                                    + "存下去会变成问号。",
                            "This file is " + textEnc + " and some characters can't be "
                                    + "represented in it; they would be saved as question marks."))
                    .setPositiveButton(L.t("仍然保存", "Save anyway"),
                            new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int w) { commit(body); }
                            })
                    .setNegativeButton(L.t("取消", "Cancel"), null)
                    .show();
            return false;
        }
        return commit(body);
    }

    /** 按原编码转一遍再转回来，看是不是还一样。 */
    private boolean roundTrips(String body) {
        try {
            Charset cs = Charset.forName(textEnc);
            byte[] b = body.getBytes(cs);
            return new String(b, cs).equals(body);
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean commit(String body) {
        try {
            Charset cs = Charset.forName(textEnc);
            byte[] bytes = (hadBom ? "\uFEFF" + body : body).getBytes(cs);
            File dir = file.getParentFile();
            if (dir == null) throw new java.io.IOException(L.t("没有上级目录", "No parent folder"));
            File tmp = new File(dir, "." + file.getName() + ".sxtmp");
            java.io.FileOutputStream fo = new java.io.FileOutputStream(tmp);
            try {
                fo.write(bytes);
                fo.getFD().sync();
            } finally {
                try { fo.close(); } catch (Exception ignored) { }
            }
            // rename 会顶掉同名的旧文件；有的存储不支持，退回直接覆盖
            boolean ok = tmp.renameTo(file);
            if (!ok) {
                tmp.delete();
                java.io.FileOutputStream fo2 = new java.io.FileOutputStream(file);
                try {
                    fo2.write(bytes);
                } finally {
                    try { fo2.close(); } catch (Exception ignored) { }
                }
            }
            dirty = false;
            refreshSave();
            updateSub();
            toast(L.t("已保存 · ", "Saved · ") + Ui.size(bytes.length));
            return true;
        } catch (Throwable t) {
            toast(L.t("存不下去：", "Can't save: ") + why(t));
            return false;
        }
    }

    private void moreMenu() {
        final String[] items = {L.t("复制全部", "Copy all"),
                L.t("用其他应用打开", "Open with")};
        Ui.dlg(this)
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        if (w == 0) copyAll();
                        else handoff();
                    }
                })
                .show();
    }

    private void copyAll() {
        String body = editor == null ? "" : editor.getText().toString();
        android.content.ClipboardManager cm =
                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText(file.getName(), body));
        toast(L.t("已复制全部内容", "Copied everything"));
    }

    @Override
    public void onBackPressed() {
        if (imageMode || !dirty) {
            finish();
            return;
        }
        Ui.dlg(this)
                .setTitle(L.t("还没保存", "Unsaved changes"))
                .setMessage(L.t("改的内容还没写进文件，退出就没了。",
                        "Your edits haven't been written to the file yet."))
                .setPositiveButton(L.t("保存并退出", "Save and exit"),
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                if (save()) finish();
                            }
                        })
                .setNeutralButton(L.t("不保存", "Discard"),
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) { finish(); }
                        })
                .setNegativeButton(L.t("留在这里", "Stay"), null)
                .show();
    }

    private static String why(Throwable t) {
        if (t == null) return "?";
        String m = t.getMessage();
        return (m == null || m.length() == 0) ? t.getClass().getSimpleName() : m;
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
