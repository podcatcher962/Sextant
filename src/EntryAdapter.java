package cn.lanlan.sextant;

import android.content.Context;
import android.graphics.Bitmap;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/** 行布局全部代码拼，省掉一套 layout 资源；图标按扩展名缓存。 */
public class EntryAdapter extends BaseAdapter {

    private final Context ctx;
    private final ArrayList<Entry> data = new ArrayList<>();
    private final HashSet<String> sel = new HashSet<>();
    private boolean selecting;
    private final HashMap<String, Bitmap> iconCache = new HashMap<>();
    private final HashMap<String, Bitmap> checkCache = new HashMap<>();

    public EntryAdapter(Context c) {
        this.ctx = c;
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

        row.icon.setImageBitmap(iconFor(e));
        row.name.setText(e.name);

        String meta;
        if (e.dir) {
            meta = L.t("文件夹", "Folder");
        } else {
            String ext = Ui.extOf(e.name);
            meta = Ui.size(e.size);
            if (ext.length() > 0) meta = ext.toUpperCase() + " · " + meta;
        }
        String when = Ui.when(e.mtime);
        if (when.length() > 0) meta = meta + " · " + when;
        // 搜索结果把位置放最前，比大小和时间有用
        if (e.sub != null && e.sub.length() > 0) meta = e.sub + "  ·  " + meta;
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
