/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

/**
 * 回收站。列表里是这段时间删掉的东西，点一下可以还原或者彻底删掉。
 * 只做单项操作，不做多选 —— 回收站本来就该是「翻一翻，捡回来」的地方，
 * 批量操作在这儿没什么用。
 */
public class TrashActivity extends Activity {

    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;

    private final ArrayList<Trash.Item> items = new ArrayList<Trash.Item>();
    private Adapter adapter;
    private TextView empty, total;
    private TextView btnClear;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        L.load(this);
        Ui.applyTheme(this);   // 颜色要在建界面之前定下
        Ui.init(this);
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            getWindow().getDecorView().setSystemUiVisibility(
                    Ui.dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        buildUi();
        load();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.addView(makeTopBar());

        adapter = new Adapter();
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(new ColorDrawable(0x00000000));
        list.setCacheColorHint(0);
        list.setVerticalScrollBarEnabled(false);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        list.setClipToPadding(false);
        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                ask(items.get(pos));
            }
        });

        empty = new TextView(this);
        empty.setText(L.t("回收站是空的", "The recycle bin is empty"));
        empty.setTextColor(Ui.DIM);
        empty.setTextSize(14f);
        empty.setGravity(Gravity.CENTER);

        android.widget.FrameLayout wrap = new android.widget.FrameLayout(this);
        wrap.setLayoutParams(new LinearLayout.LayoutParams(MP, 0, 1f));
        wrap.addView(list, new android.widget.FrameLayout.LayoutParams(MP, MP));
        wrap.addView(empty, new android.widget.FrameLayout.LayoutParams(MP, MP));
        list.setEmptyView(empty);
        root.addView(wrap);

        setContentView(root);
    }

    private LinearLayout makeTopBar() {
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
        int p = Ui.dp(this, 10);
        back.setPadding(p, p, p, p);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        bar.addView(back);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WC, 1f);
        clp.leftMargin = Ui.dp(this, 6);
        col.setLayoutParams(clp);

        TextView title = new TextView(this);
        title.setText(L.t("回收站", "Recycle bin"));
        title.setTextSize(17f);
        title.setTextColor(Ui.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(title);

        total = new TextView(this);
        total.setTextSize(11f);
        total.setTextColor(Ui.DIM);
        total.setText(L.t("删除的东西放这儿，" + Trash.KEEP_DAYS + " 天后自动清掉",
                "Deleted items land here, cleared after " + Trash.KEEP_DAYS + " days"));
        col.addView(total);

        bar.addView(col);

        btnClear = new TextView(this);
        btnClear.setText(L.t("清空", "Empty"));
        btnClear.setTextSize(14f);
        btnClear.setTextColor(Ui.DANGER);
        btnClear.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        btnClear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { askClear(); }
        });
        bar.addView(btnClear);

        bar.addView(Ui.langPill(this));
        return bar;
    }

    private void load() {
        // 进页面顺手清一遍过期的，省得用户还要自己点
        Trash.sweep();
        items.clear();
        items.addAll(Trash.list());
        adapter.notifyDataSetChanged();
        boolean any = !items.isEmpty();
        btnClear.setVisibility(any ? View.VISIBLE : View.GONE);
        total.setText(any
                ? L.t(items.size() + " 项 · " + Ui.size(Trash.size()), items.size() + " items · " + Ui.size(Trash.size()))
                : L.t("删除的东西放这儿，" + Trash.KEEP_DAYS + " 天后自动清掉",
                    "Deleted items land here, cleared after " + Trash.KEEP_DAYS + " days"));
    }

    private void ask(final Trash.Item it) {
        final String[] opts = {
                L.t("还原到原位置", "Restore to original place"),
                L.t("彻底删除", "Delete forever")};
        AlertDialog d = Ui.dlg(this)
                .setTitle(it.name())
                .setItems(opts, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dlg, int w) {
                        ArrayList<Trash.Item> one = new ArrayList<Trash.Item>();
                        one.add(it);
                        if (w == 0) {
                            int n = Trash.restore(one);
                            toast(n > 0 ? L.t("已还原到 " + it.parent(), "Restored to " + it.parent())
                                    : L.t("还原不了，原位置可能没有写权限", "Couldn't restore: no write permission"));
                        } else {
                            Trash.purge(one);
                            toast(L.t("已彻底删除", "Deleted forever"));
                        }
                        load();
                    }
                })
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .create();
        d.show();
    }

    private void askClear() {
        final AlertDialog d = Ui.dlg(this)
                .setTitle(L.t("清空回收站", "Empty recycle bin"))
                .setMessage(L.t("里面的 " + items.size() + " 项会被永久删掉，找不回来。",
                        "All " + items.size() + " items will be gone for good."))
                .setPositiveButton(L.t("清空", "Empty"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dlg, int w) {
                        Trash.clear();
                        toast(L.t("已清空", "Emptied"));
                        load();
                    }
                })
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface x) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(Ui.DANGER);
            }
        });
        d.show();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private class Adapter extends BaseAdapter {
        public int getCount() { return items.size(); }
        public Object getItem(int i) { return items.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int pos, View reuse, ViewGroup parent) {
            LinearLayout row;
            ImageView ic;
            TextView name, meta;
            if (reuse == null) {
                row = new LinearLayout(TrashActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                int ph = Ui.dp(TrashActivity.this, 16), pv = Ui.dp(TrashActivity.this, 11);
                row.setPadding(ph, pv, ph, pv);
                row.setMinimumHeight(Ui.dp(TrashActivity.this, 64));

                ic = new ImageView(TrashActivity.this);
                int sz = Ui.dp(TrashActivity.this, 40);
                ic.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
                ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
                row.addView(ic);

                LinearLayout col = new LinearLayout(TrashActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WC, 1f);
                clp.leftMargin = Ui.dp(TrashActivity.this, 14);
                col.setLayoutParams(clp);

                name = new TextView(TrashActivity.this);
                name.setTextSize(16f);
                name.setTextColor(Ui.INK);
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                col.addView(name);

                meta = new TextView(TrashActivity.this);
                meta.setTextSize(12f);
                meta.setTextColor(Ui.SUB);
                meta.setSingleLine(true);
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(WC, WC);
                mlp.topMargin = Ui.dp(TrashActivity.this, 3);
                meta.setLayoutParams(mlp);
                col.addView(meta);

                row.addView(col);
                row.setTag(new View[]{ic, name, meta});
            } else {
                row = (LinearLayout) reuse;
                View[] v = (View[]) row.getTag();
                ic = (ImageView) v[0];
                name = (TextView) v[1];
                meta = (TextView) v[2];
            }
            Trash.Item it = items.get(pos);
            ic.setImageBitmap(Ui.icon(TrashActivity.this, it.name(), it.wasDir));
            name.setText(it.name());
            meta.setText(it.parent() + "  ·  "
                    + L.t(Ui.when(it.when) + " 删的", "deleted " + Ui.when(it.when)));
            return row;
        }
    }
}
