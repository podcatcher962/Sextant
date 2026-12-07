/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** 网络存储列表：添加、编辑、删除，点一条进浏览页。 */
public class NetActivity extends Activity {

    static final String EXTRA_ID = "store_id";

    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;

    private LinearLayout rows;
    private TextView empty;
    private List<Remote> items = new ArrayList<Remote>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        L.load(this);
        Ui.applyTheme(this);   // 颜色要在建界面之前定下
        // 自测入口：MIUI 不让 adb 点屏，只能靠参数把一条配置塞进来再直接进浏览页。
        // 格式 type|host|port|path|user|pass，type 用 0/1/2/3（SMB/WebDAV/FTP/SFTP）。
        String quick = getIntent() == null ? null : getIntent().getStringExtra("quick");
        if (quick != null) {
            Remote r = parseQuick(quick);
            if (r != null) {
                List<Remote> all = Remote.load(this);
                all.add(r);
                Remote.save(this, all);
                Intent i = new Intent(this, NetBrowseActivity.class);
                i.putExtra(EXTRA_ID, r.id);
                String[] seg = quick.split("\\|", -1);
                i.putExtra("open", seg.length > 6 ? seg[6] : "");
                i.putExtra("selftest", seg.length > 7 && "1".equals(seg[7]));
                startActivity(i);
                finish();
                return;
            }
        }
        setContentView(build());
    }

    private static Remote parseQuick(String s) {
        String[] a = s.split("\\|", -1);
        if (a.length < 6) return null;
        Remote r = new Remote();
        r.id = System.currentTimeMillis();
        try {
            r.type = Integer.parseInt(a[0]);
            r.port = Integer.parseInt(a[2]);
        } catch (Exception e) {
            return null;
        }
        r.host = a[1];
        r.path = a[3];
        r.user = a[4];
        r.pass = a[5];
        r.name = a.length > 8 && a[8].length() > 0 ? a[8] : r.host;
        return r;
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setFitsSystemWindows(true);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.BG2);
        bar.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));

        bar.addView(iconBtn("back", Ui.INK, new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        }));

        TextView title = new TextView(this);
        title.setText(L.t("网络存储", "Network storage"));
        title.setTextSize(17f);
        title.setTextColor(Ui.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, WC, 1f);
        tlp.leftMargin = Ui.dp(this, 6);
        title.setLayoutParams(tlp);
        bar.addView(title);

        bar.addView(iconBtn("plus", Ui.ACCENT, new View.OnClickListener() {
            public void onClick(View v) {
                edit(null);
            }
        }));
        bar.addView(Ui.langPill(this));
        root.addView(bar);
        root.addView(hairline());

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(MP, 0, 1f));
        sv.setFillViewport(true);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        empty = new TextView(this);
        empty.setText(L.t("还没有添加网络存储。\n\n点右上角的加号，填上地址和账号，\n就能在手机上直接翻 SMB、WebDAV、FTP、SFTP。", "No network storage yet.\n\nTap + at the top right, enter an address and account,\nthen browse SMB, WebDAV, FTP and SFTP right on your phone."));
        empty.setTextSize(14f);
        empty.setTextColor(Ui.DIM);
        empty.setLineSpacing(Ui.dp(this, 4), 1f);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(Ui.dp(this, 32), Ui.dp(this, 72), Ui.dp(this, 32), Ui.dp(this, 32));
        box.addView(empty);

        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        box.addView(rows);

        sv.addView(box);
        root.addView(sv);
        return root;
    }

    private void reload() {
        items = Remote.load(this);
        rows.removeAllViews();
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        for (Remote r : items) rows.addView(rowOf(r));
    }

    private View rowOf(final Remote r) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int ph = Ui.dp(this, 16), pv = Ui.dp(this, 12);
        row.setPadding(ph, pv, ph, pv);
        row.setBackgroundColor(Ui.BG);
        row.setMinimumHeight(Ui.dp(this, 66));

        ImageView ic = new ImageView(this);
        int isz = Ui.dp(this, 38);
        ic.setLayoutParams(new LinearLayout.LayoutParams(isz, isz));
        ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ic.setImageBitmap(Ui.glyph(this, "net", Ui.ACCENT));
        row.addView(ic);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WC, 1f);
        clp.leftMargin = Ui.dp(this, 14);
        col.setLayoutParams(clp);

        TextView name = new TextView(this);
        name.setText(r.name.length() > 0 ? r.name : r.host);
        name.setTextSize(16f);
        name.setTextColor(Ui.INK);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(name);

        TextView sub = new TextView(this);
        sub.setText(r.summary());
        sub.setTextSize(12f);
        sub.setTextColor(Ui.SUB);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(WC, WC);
        slp.topMargin = Ui.dp(this, 3);
        sub.setLayoutParams(slp);
        col.addView(sub);
        row.addView(col);

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(20f);
        arrow.setTextColor(Ui.DIM);
        row.addView(arrow);

        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(NetActivity.this, NetBrowseActivity.class);
                i.putExtra(EXTRA_ID, r.id);
                startActivity(i);
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                menu(r);
                return true;
            }
        });
        return row;
    }

    private void menu(final Remote r) {
        Ui.dlg(this)
                .setItems(new String[]{L.t("编辑", "Edit"), L.t("删除", "Delete")}, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) {
                        if (i == 0) {
                            edit(r);
                        } else {
                            confirmDelete(r);
                        }
                    }
                })
                .show();
    }

    private void confirmDelete(final Remote r) {
        Ui.dlg(this)
                .setTitle(L.t("删除这个存储？", "Remove this storage?"))
                .setMessage(L.t("只删手机里保存的配置，服务器上的文件不动。", "Only the settings saved on this phone are removed. Files on the server stay."))
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .setPositiveButton(L.t("删除", "Delete"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) {
                        List<Remote> all = Remote.load(NetActivity.this);
                        for (int k = all.size() - 1; k >= 0; k--) {
                            if (all.get(k).id == r.id) all.remove(k);
                        }
                        Remote.save(NetActivity.this, all);
                        reload();
                    }
                })
                .show();
    }

    // ------------------------------------------------------------ 表单

    private TextView typeView;
    private EditText fName, fHost, fPort, fPath, fUser, fPass, fDomain;
    private CheckBox cPassive, cTls, cInsecure;
    private LinearLayout domainBox;
    private int type;

    private void edit(final Remote src) {
        final Remote r = src == null ? new Remote() : src;
        type = src == null ? Remote.SMB : src.type;

        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        box.setPadding(pad, Ui.dp(this, 8), pad, Ui.dp(this, 8));

        typeView = new TextView(this);
        typeView.setText(Remote.TYPE_NAME[type]);
        typeView.setTextSize(15f);
        typeView.setTextColor(Ui.ACCENT);
        typeView.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        typeView.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Ui.dlg(NetActivity.this)
                        .setTitle(L.t("类型", "Type"))
                        .setSingleChoiceItems(Remote.TYPE_NAME, type,
                                new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int i) {
                                        type = i;
                                        typeView.setText(Remote.TYPE_NAME[i]);
                                        domainBox.setVisibility(
                                                type == Remote.SMB ? View.VISIBLE : View.GONE);
                                        if (fPort.getText().toString().trim().length() == 0
                                                || isDefaultPort(fPort.getText().toString())) {
                                            fPort.setText(String.valueOf(Remote.DEF_PORT[i]));
                                        }
                                        d.dismiss();
                                    }
                                })
                        .show();
            }
        });
        box.addView(label(L.t("类型", "Type")));
        box.addView(typeView);

        fName = field(box, L.t("名称（随便起，留空就用地址）", "Name (anything; blank uses the address)"), r.name, InputType.TYPE_CLASS_TEXT);
        fHost = field(box, L.t("主机 / IP", "Host / IP"), r.host, InputType.TYPE_CLASS_TEXT);
        fPort = field(box, L.t("端口", "Port"), String.valueOf(r.port > 0 ? r.port : Remote.DEF_PORT[type]),
                InputType.TYPE_CLASS_NUMBER);
        fPath = field(box, L.t("路径（留空是根）", "Path (blank = root)"), r.path, InputType.TYPE_CLASS_TEXT);
        fUser = field(box, L.t("用户名", "Username"), r.user, InputType.TYPE_CLASS_TEXT);
        fPass = field(box, L.t("密码", "Password"), r.pass,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        domainBox = new LinearLayout(this);
        domainBox.setOrientation(LinearLayout.VERTICAL);
        fDomain = field(domainBox, L.t("域（SMB 可选，工作组一般填 WORKGROUP）", "Domain (SMB only, usually WORKGROUP)"), r.domain,
                InputType.TYPE_CLASS_TEXT);
        domainBox.setVisibility(type == Remote.SMB ? View.VISIBLE : View.GONE);
        box.addView(domainBox);

        cPassive = check(box, L.t("FTP 用被动模式（绝大多数服务器都要开）", "Passive mode for FTP (needed by most servers)"), r.passive);
        cTls = check(box, L.t("加密连接（WebDAV 走 https / FTP 走 FTPS）", "Encrypted (https for WebDAV / FTPS for FTP)"), r.tls);
        cInsecure = check(box, L.t("忽略证书错误（群晖这类自签证书才需要）", "Ignore certificate errors (self-signed certs only)"), r.insecure);

        TextView tip = new TextView(this);
        tip.setText(L.t("密码存在应用自己的目录里，别的应用读不到；但只是编码保存，不是加密。", "The password sits in this app's private folder, unreadable by other apps. It is encoded, not encrypted."));
        tip.setTextSize(11.5f);
        tip.setTextColor(Ui.DIM);
        tip.setPadding(0, Ui.dp(this, 14), 0, 0);
        box.addView(tip);

        sv.addView(box);

        Ui.dlg(this)
                .setTitle(src == null ? L.t("添加网络存储", "Add network storage") : L.t("编辑", "Edit"))
                .setView(sv)
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .setPositiveButton(L.t("保存", "Save"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) {
                        save(r, src == null);
                    }
                })
                .show();
    }

    private boolean isDefaultPort(String s) {
        try {
            int p = Integer.parseInt(s.trim());
            for (int x : Remote.DEF_PORT) if (x == p) return true;
        } catch (Exception ignored) {
        }
        return false;
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(12f);
        t.setTextColor(Ui.SUB);
        t.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 2));
        return t;
    }

    private EditText field(LinearLayout box, String hint, String val, int inputType) {
        box.addView(label(hint));
        EditText e = new EditText(this);
        e.setText(val == null ? "" : val);
        e.setTextSize(15f);
        e.setTextColor(Ui.INK);
        e.setHint(hint);
        e.setHintTextColor(Ui.DIM);
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        box.addView(e);
        return e;
    }

    private CheckBox check(LinearLayout box, String text, boolean on) {
        CheckBox c = new CheckBox(this);
        c.setText(text);
        c.setTextSize(13f);
        c.setTextColor(Ui.INK);
        c.setChecked(on);
        c.setPadding(0, Ui.dp(this, 8), 0, 0);
        box.addView(c);
        return c;
    }

    private void save(Remote r, boolean isNew) {
        String host = fHost.getText().toString().trim();
        if (host.length() == 0) {
            toast(L.t("主机不能空", "Host can't be empty"));
            return;
        }
        int port;
        try {
            port = Integer.parseInt(fPort.getText().toString().trim());
        } catch (Exception e) {
            port = Remote.DEF_PORT[type];
        }
        r.type = type;
        r.name = fName.getText().toString().trim();
        if (r.name.length() == 0) r.name = host;
        r.host = host;
        r.port = port;
        r.path = fPath.getText().toString().trim();
        r.user = fUser.getText().toString().trim();
        r.pass = fPass.getText().toString();
        r.domain = fDomain.getText().toString().trim();
        r.passive = cPassive.isChecked();
        r.tls = cTls.isChecked();
        r.insecure = cInsecure.isChecked();
        if (isNew) r.id = System.currentTimeMillis();

        List<Remote> all = Remote.load(this);
        boolean replaced = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id == r.id) {
                all.set(i, r);
                replaced = true;
                break;
            }
        }
        if (!replaced) all.add(r);
        Remote.save(this, all);
        reload();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------ 小件

    private View hairline() {
        View v = new View(this);
        v.setBackgroundColor(Ui.LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(MP, Math.max(1, Ui.dp(this, 0.7f))));
        return v;
    }

    private ImageView iconBtn(String kind, int color, View.OnClickListener l) {
        ImageView iv = new ImageView(this);
        int s = Ui.dp(this, 44);
        iv.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setImageBitmap(Ui.glyph(this, kind, color));
        int p = Ui.dp(this, 10);
        iv.setPadding(p, p, p, p);
        iv.setOnClickListener(l);
        return iv;
    }
}
