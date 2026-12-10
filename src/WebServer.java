/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.util.Log;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Enumeration;
import java.util.Locale;
import java.util.concurrent.Semaphore;

/**
 * 「用浏览器看手机」——一个只读的 HTTP 服务，只在 Wi-Fi 上、只给一个文件夹、几分钟就自己关。
 *
 * 设计上的几条硬规矩，代码里逐条落实，不靠界面提醒：
 *
 * 1. 只读。只认 GET / HEAD，PUT、POST、DELETE、MKCOL、PROPFIND 一律 405。
 *    没有登录、没有上传、没有改名删除——就算地址被别人看到，最坏结果是「被看」。
 * 2. 只共享一个文件夹，而且这个文件夹不能是存储根、不能是 /Android 底下。
 *    每个请求都要把规范化后的真实路径和根比一遍（防 ../ 与符号链接跑出去）。
 * 3. 不露底层结构：页面上只显示相对路径，绝对路径一个字符都不出现；
 *    隐藏文件（点开头）既不列也不给访问；Android/data、Android/obb 直接拒。
 * 4. 地址里带一次性口令，每次开启重新生成，关掉立即作废。
 *    写进 URL 路径而不是查询串，避免被当成 Referer 带出去。
 * 5. 超时自关：5 分钟没人访问、总时长超过 30 分钟、网络换了、口令被连猜 8 次，
 *    四种情况都会自己停，不需要用户记得关。
 * 6. 只绑在 Wi-Fi 那个 IPv4 上，不绑 0.0.0.0——移动数据接口根本不会响应；
 *    启动前还要求这个地址是私有网段（192.168/10./172.16-31），否则拒绝开。
 * 7. 响应一律 no-store，不缓存；带 nosniff 与 CSP，页面里没有任何外部资源。
 */
public final class WebServer {

    private static final String TAG = "SextantShare";

    /** 多久没人访问就自动关。 */
    public static final long IDLE_MS = 5 * 60 * 1000L;
    /** 一次开启最长活多久，到点就关，免得用户忘了。 */
    public static final long MAX_MS = 30 * 60 * 1000L;
    /** 同时处理的连接数上限，防止被刷。 */
    private static final int MAX_CONN = 8;
    /** 请求头上限，超了直接断。 */
    private static final int MAX_HEAD = 8 * 1024;
    /** 口令连错多少次就停服。 */
    private static final int BAD_LIMIT = 8;
    private static final int SOCK_TIMEOUT = 12000;
    /** 目录里最多列这么多条，再多就是翻不完的页面。 */
    private static final int LIST_MAX = 2000;

    private static final String SD = "/storage/emulated/0";

    /** 一个也不给开的地方：根、各存储卷、系统目录。 */
    private static final String[] NO_ROOT = {
            "/", "/storage", "/storage/emulated", "/storage/self", "/storage/self/primary",
            "/sdcard", "/mnt", "/system", "/data", "/proc", "/sys", "/dev", "/vendor",
            "/apex", "/product", "/metadata", "/cache", "/config", "/efs", "/root", "/init"
    };

    private static volatile WebServer cur;
    private static volatile Runnable onChange;

    private final File root;
    private final String rootCanon;
    private final String token;
    private final String ip;
    private final int port;
    private final ServerSocket ss;
    private final long startedAt = System.currentTimeMillis();
    private final Semaphore slots = new Semaphore(MAX_CONN, true);
    private final Object peerLock = new Object();
    private final ArrayList<String> peers = new ArrayList<String>();

    private volatile long lastHit = System.currentTimeMillis();
    private volatile boolean stopped;
    private volatile String why = "";
    private volatile int hits;
    private volatile int badTokens;
    private volatile String doing = "";

    private WebServer(File root, String rootCanon, String token, String ip, int port, ServerSocket ss) {
        this.root = root;
        this.rootCanon = rootCanon;
        this.token = token;
        this.ip = ip;
        this.port = port;
        this.ss = ss;
    }

    // ------------------------------------------------------------ 对外

    /** 正在跑的那个。没有就是 null。 */
    public static WebServer get() { return cur; }

    public static boolean isOn() { return cur != null; }

    /** 服务状态变了（连上、传完、自己关了）叫一声，Service 用它在通知栏上刷新。 */
    public static void setOnChange(Runnable r) { onChange = r; }

    public static synchronized WebServer start(File dir) throws IOException {
        if (cur != null) return cur;
        String bad = rootProblem(dir);
        if (bad != null) throw new IOException(bad);

        String ip = ipv4();
        if (ip == null) {
            throw new IOException(L.t("没有连上 Wi-Fi。请先连到和电脑同一个路由器的 Wi-Fi。",
                    "Not on Wi-Fi. Join the same Wi-Fi network as the computer first."));
        }

        ServerSocket ss = null;
        int port = 0;
        // 只绑这一个地址：手机数据流量那个接口根本没有监听，外面进不来。
        // 8080 被占就往后找，最后让系统随便给一个。
        int[] tryPort = {8080, 8081, 8082, 8090, 0};
        for (int i = 0; i < tryPort.length && ss == null; i++) {
            ServerSocket s = null;
            try {
                s = new ServerSocket();
                s.setReuseAddress(false);
                s.bind(new InetSocketAddress(InetAddress.getByName(ip), tryPort[i]), 16);
                port = s.getLocalPort();
                ss = s;
            } catch (IOException e) {
                if (s != null) { try { s.close(); } catch (IOException ig) { /* 忽略 */ } }
            }
        }
        if (ss == null) {
            throw new IOException(L.t("端口都被占用了，关掉别的占端口的程序再试。",
                    "Every port tried was busy. Close whatever is holding them and retry."));
        }

        WebServer w = new WebServer(dir, dir.getCanonicalPath(), newToken(), ip, port, ss);
        cur = w;
        w.startAccept();
        w.startGuard();
        w.ping();
        return w;
    }

    public static void stop(String reason) {
        WebServer w = cur;
        if (w != null) w.shutdown(reason);
    }

    public String url() {
        return "http://" + ip + ":" + port + "/t/" + token;
    }

    public String ip() { return ip; }

    public int port() { return port; }

    /** 共享的是哪个目录。界面要显示给用户看，所以这里只给名字，不给整条路径。 */
    public String rootName() { return root.getName(); }

    public int hits() { return hits; }

    public String doing() { return doing; }

    /** 还剩多少秒自动关（空闲计时）。 */
    public int idleLeft() {
        long left = IDLE_MS - (System.currentTimeMillis() - lastHit);
        return left <= 0 ? 0 : (int) (left / 1000);
    }

    /** 这次总共还能开多少秒。 */
    public int lifeLeft() {
        long left = MAX_MS - (System.currentTimeMillis() - startedAt);
        return left <= 0 ? 0 : (int) (left / 1000);
    }

    /** 最近连过来的人，新的在前。 */
    public ArrayList<String> peers() {
        synchronized (peerLock) {
            return new ArrayList<String>(peers);
        }
    }

    public String whyStopped() { return why; }

    private void ping() {
        Runnable r = onChange;
        if (r != null) {
            try { r.run(); } catch (Throwable t) { Log.w(TAG, "onChange 出错：" + t, t); }
        }
    }

    private void shutdown(String reason) {
        if (stopped) return;
        stopped = true;
        if (reason != null && reason.length() > 0) why = reason;
        try { ss.close(); } catch (IOException ig) { /* 关的时候报错无所谓 */ }
        synchronized (WebServer.class) {
            if (cur == this) cur = null;
        }
        ping();
        Log.i(TAG, "已停止：" + why);
    }

    // ------------------------------------------------------------ 地址与根目录的准入

    /**
     * 当前 Wi-Fi 的 IPv4。优先 wlan/ap 这类接口，只认私有网段——
     * 拿不到就说明没连 Wi-Fi，服务不该开。
     */
    public static String ipv4() {
        String fallback = null;
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            while (nis != null && nis.hasMoreElements()) {
                NetworkInterface ni = nis.nextElement();
                if (ni == null || !ni.isUp() || ni.isLoopback()) continue;
                String n = ni.getName() == null ? "" : ni.getName().toLowerCase(Locale.ROOT);
                boolean wifi = n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("swlan")
                        || n.startsWith("eth");
                Enumeration<InetAddress> as = ni.getInetAddresses();
                while (as.hasMoreElements()) {
                    InetAddress a = as.nextElement();
                    if (!(a instanceof Inet4Address)) continue;
                    String s = a.getHostAddress();
                    if (!isPrivate(s)) continue;
                    if (wifi) return s;
                    if (fallback == null) fallback = s;
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "枚举网卡失败：" + t, t);
        }
        return fallback;
    }

    public static boolean isPrivate(String s) {
        if (s == null) return false;
        if (s.startsWith("192.168.") || s.startsWith("10.")) return true;
        if (s.startsWith("172.")) {
            int i = s.indexOf('.');
            int j = s.indexOf('.', i + 1);
            if (i > 0 && j > i) {
                try {
                    int n = Integer.parseInt(s.substring(i + 1, j));
                    return n >= 16 && n <= 31;
                } catch (NumberFormatException e) {
                    return false;
                }
            }
        }
        return false;
    }

    /**
     * 这个目录能不能共享。返回 null = 可以，否则返回给用户看的原因。
     *
     * 卡住三类：整根（存储卷、/、/sdcard）、系统目录（/system /data /proc …）、
     * 以及内部存储里的 Android 整个目录。要求至少是某个存储卷里的一层子目录。
     */
    public static String rootProblem(File f) {
        if (f == null) return L.t("没有选定文件夹。", "No folder selected.");
        if (!f.isDirectory()) return L.t("这里不是一个文件夹。", "That is not a folder.");
        String c;
        try {
            c = f.getCanonicalPath();
        } catch (IOException e) {
            return L.t("这个路径打不开。", "That path cannot be opened.");
        }
        for (int i = 0; i < NO_ROOT.length; i++) {
            if (NO_ROOT[i].equals(c)) {
                return L.t("存储的根目录不能共享。请先进到一个具体的文件夹，再打开这个功能。",
                        "The storage root cannot be shared. Open a specific folder first.");
            }
        }
        String[] sys = {"/system/", "/data/", "/proc/", "/sys/", "/dev/", "/vendor/",
                "/apex/", "/product/", "/metadata/", "/config/", "/efs/", "/root/"};
        for (int i = 0; i < sys.length; i++) {
            if (c.startsWith(sys[i])) {
                return L.t("系统目录不能共享。", "System directories cannot be shared.");
            }
        }
        if (c.equals(SD + "/Android") || c.startsWith(SD + "/Android/")) {
            return L.t("Android 目录不能共享（应用的私有数据都在里面）。换个普通文件夹。",
                    "The Android folder cannot be shared — it holds app-private data. Pick a normal folder.");
        }
        // 必须至少是某个卷里面的一层：/storage/emulated/0/X 或 /storage/ABCD-1234/X
        // 注意这里只挡「卷的容器」——父目录是 /storage/emulated/0 恰恰说明 f 就是
        // 存储根下面那一层（Download、DCIM 这种），是正常要共享的，不能算根。
        String parent = f.getParentFile() == null ? null : f.getParentFile().getAbsolutePath();
        if (parent == null) {
            return L.t("存储的根目录不能共享。", "The storage root cannot be shared.");
        }
        if (parent.equals("/storage") || parent.equals("/storage/emulated")
                || parent.equals("/sdcard") || parent.equals("/mnt") || "/".equals(parent)) {
            return L.t("存储的根目录不能共享。请先进到一个具体的文件夹，再打开这个功能。",
                    "The storage root cannot be shared. Open a specific folder first.");
        }
        if (c.length() < 5) {
            return L.t("这个目录太靠上了，换一个具体点的文件夹。",
                    "That folder is too close to the top. Pick something more specific.");
        }
        return null;
    }

    /** 路径里不许出现的东西：Android 的私有数据目录。点开头的段在解析时已经挡掉了。 */
    private static boolean sensitive(String c) {
        return c.contains("/Android/data") || c.contains("/Android/obb")
                || c.contains("/Android/media") || c.contains("/Android/user")
                || c.contains("/Android/system");
    }

    // ------------------------------------------------------------ 线程

    private void startAccept() {
        Thread t = new Thread(new Runnable() {
            public void run() {
                while (!stopped) {
                    Socket s = null;
                    try {
                        s = ss.accept();
                    } catch (IOException e) {
                        if (!stopped) Log.w(TAG, "accept 停了：" + e);
                        break;
                    }
                    final Socket fs = s;
                    Thread h = new Thread(new Runnable() {
                        public void run() { handle(fs); }
                    }, "share-conn");
                    h.setDaemon(true);
                    h.start();
                }
            }
        }, "share-accept");
        t.setDaemon(true);
        t.start();
    }

    /** 看门线程：超时、换网、活太久，三种都自己关。 */
    private void startGuard() {
        Thread t = new Thread(new Runnable() {
            public void run() {
                while (!stopped) {
                    try { Thread.sleep(5000L); } catch (InterruptedException e) { break; }
                    if (stopped) break;
                    long now = System.currentTimeMillis();
                    if (now - lastHit > IDLE_MS) {
                        shutdown(L.t("有 5 分钟没人访问，已经自动关闭。",
                                "Closed itself — nobody connected for 5 minutes."));
                        break;
                    }
                    if (now - startedAt > MAX_MS) {
                        shutdown(L.t("已经开了 30 分钟，按规矩自动关掉了。要用再开一次。",
                                "Closed itself after 30 minutes. Turn it on again if you still need it."));
                        break;
                    }
                    String now4 = ipv4();
                    if (now4 == null || !now4.equals(ip)) {
                        shutdown(L.t("网络变了（Wi-Fi 断开或换了网），已经自动关闭。",
                                "Network changed (Wi-Fi dropped or switched), so it closed itself."));
                        break;
                    }
                    ping();
                }
            }
        }, "share-guard");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------ 一个连接

    private void handle(Socket s) {
        if (stopped) { closeQuietly(s); return; }
        if (!slots.tryAcquire()) { closeQuietly(s); return; }
        InputStream in = null;
        OutputStream out = null;
        try {
            s.setSoTimeout(SOCK_TIMEOUT);
            s.setTcpNoDelay(true);
            in = new BufferedInputStream(s.getInputStream());
            out = new BufferedOutputStream(s.getOutputStream(), 16384);

            String[] head = readHead(in);
            if (head == null || head.length == 0) return;

            String[] line = head[0].split(" ");
            if (line.length < 3) { sendText(out, 400, L.t("请求格式不对", "Bad request")); return; }
            String method = line[0];
            String target = line[1];

            if (!"GET".equals(method) && !"HEAD".equals(method)) {
                // 只读：写、改、删、列属性一律不接
                sendText(out, 405, L.t("这里只能看，不能改。Sextant 的共享是只读的。",
                        "Read-only. Sextant's share never accepts writes."));
                return;
            }

            String rawPath = target;
            int q = rawPath.indexOf('?');
            if (q >= 0) rawPath = rawPath.substring(0, q);
            int h = rawPath.indexOf('#');
            if (h >= 0) rawPath = rawPath.substring(0, h);
            String path = pct(rawPath);

            touch(s);

            String prefix = "/t/" + token;
            boolean okToken = path.equals(prefix) || path.startsWith(prefix + "/");
            if (!okToken) {
                badTokens++;
                Log.w(TAG, "口令不对，第 " + badTokens + " 次");
                if (badTokens >= BAD_LIMIT) {
                    shutdown(L.t("有人在连续试错的地址，已经自动关闭。",
                            "Someone kept guessing the address, so it closed itself."));
                }
                sendText(out, 403, L.t("地址不对。请用手机上显示的那一长串地址打开。",
                        "Wrong address. Use the full link shown on the phone."));
                return;
            }

            String rel = path.length() <= prefix.length() ? "" : path.substring(prefix.length() + 1);
            File f = resolve(rel);
            if (f == null) {
                sendText(out, 403, L.t("这个位置不给看。", "That location is not shared."));
                return;
            }
            if (!f.exists()) {
                sendText(out, 404, L.t("没有这个文件或文件夹。", "No such file or folder."));
                return;
            }
            if (f.isDirectory()) {
                listDir(out, f, rel, "HEAD".equals(method));
            } else {
                sendFile(out, f, head, "HEAD".equals(method));
            }
        } catch (IOException e) {
            // 对方中途关掉、超时，都算正常
            Log.i(TAG, "连接结束：" + e);
        } catch (Throwable t) {
            Log.w(TAG, "处理请求出错：" + t, t);
        } finally {
            closeQuietly(s);
            slots.release();
        }
    }

    /** 记一笔「谁来过」，顺便更新空闲计时。 */
    private void touch(Socket s) {
        lastHit = System.currentTimeMillis();
        String who;
        try {
            who = s.getInetAddress() == null ? "?" : s.getInetAddress().getHostAddress();
        } catch (Throwable t) {
            who = "?";
        }
        synchronized (peerLock) {
            peers.remove(who);
            peers.add(0, who);
            while (peers.size() > 6) peers.remove(peers.size() - 1);
        }
        hits++;
    }

    /**
     * 把相对路径变成一个真实的 File，出界就返回 null。
     * 三道：段名过滤（. / .. / 点开头）、规范化比对、私有目录过滤。
     */
    private File resolve(String rel) {
        if (rel == null) return null;
        if (rel.length() == 0) return root;
        String[] seg = rel.split("/");
        for (int i = 0; i < seg.length; i++) {
            String g = seg[i];
            if (g.length() == 0) return null;
            if (".".equals(g) || "..".equals(g)) return null;
            if (g.charAt(0) == '.') return null;          // 隐藏文件一律不给
            if (g.indexOf('\0') >= 0) return null;
            if (g.indexOf('\\') >= 0) return null;
        }
        File f;
        try {
            f = new File(root, rel).getCanonicalFile();
        } catch (IOException e) {
            return null;
        }
        String c;
        try {
            c = f.getCanonicalPath();
        } catch (IOException e) {
            return null;
        }
        if (!c.equals(rootCanon) && !c.startsWith(rootCanon + File.separator)) return null;
        if (sensitive(c)) return null;
        return f;
    }

    // ------------------------------------------------------------ 列目录

    private void listDir(OutputStream out, File dir, String rel, boolean headOnly) throws IOException {
        File[] fs = dir.listFiles();
        ArrayList<File> list = new ArrayList<File>();
        if (fs != null) {
            for (int i = 0; i < fs.length; i++) {
                String n = fs[i].getName();
                if (n.length() == 0 || n.charAt(0) == '.') continue;   // 隐藏文件不列
                if (fs[i].isDirectory() && sensitive(fs[i].getAbsolutePath())) continue;
                list.add(fs[i]);
            }
        }
        Collections.sort(list, new Comparator<File>() {
            public int compare(File a, File b) {
                if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });

        StringBuilder sb = new StringBuilder(8192);
        sb.append("<!doctype html><html lang=\"").append(L.en ? "en" : "zh").append("\">")
          .append("<head><meta charset=\"utf-8\">")
          .append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
          .append("<title>Sextant</title><style>")
          .append("body{margin:0;font:16px/1.5 -apple-system,'Segoe UI',Roboto,sans-serif;color:#1b1d21;background:#f7f8fa}")
          .append("header{padding:14px 16px;background:#fff;border-bottom:1px solid #e8eaee;position:sticky;top:0}")
          .append("h1{margin:0;font-size:15px;font-weight:600}")
          .append("p.meta{margin:4px 0 0;font-size:12.5px;color:#6e7580}")
          .append("ul{list-style:none;margin:0;padding:0;background:#fff}")
          .append("li{border-bottom:1px solid #f0f1f3}")
          .append("a{display:flex;align-items:center;gap:10px;padding:13px 16px;text-decoration:none;color:#1b1d21}")
          .append("a:active{background:#eef1f5}")
          .append("i{font-style:normal;font-size:18px;width:22px;text-align:center}")
          .append("b{font-weight:400;flex:1;word-break:break-all}")
          .append("s{text-decoration:none;font-size:12px;color:#9aa1ac;white-space:nowrap}")
          .append("footer{padding:14px 16px 28px;font-size:12px;color:#9aa1ac;text-align:center}")
          .append("</style></head><body>");

        String title = rel.length() == 0 ? "/" : "/" + rel;
        sb.append("<header><h1>Sextant · ")
          .append(L.t("只读共享", "Read-only share")).append("</h1>")
          .append("<p class=\"meta\">").append(esc(title)).append(" · ")
          .append(list.size()).append(L.t(" 项", " items")).append("</p></header><ul>");

        if (rel.length() > 0) {
            String up = rel.lastIndexOf('/') < 0 ? "" : rel.substring(0, rel.lastIndexOf('/'));
            sb.append("<li><a href=\"").append(link(up)).append("\"><i>&#8593;</i><b>")
              .append(esc(L.t("上一级", "Up"))).append("</b></a></li>");
        }
        if (list.size() >= LIST_MAX) {
            sb.append("<li><a><i>&#9888;</i><b>")
              .append(esc(L.t("太多了，只显示前 2000 项。换个更里面的文件夹看。",
                      "Too many entries; only the first 2000 are shown. Open a sub-folder.")))
              .append("</b></a></li>");
        }

        SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
        for (int i = 0; i < list.size() && i < LIST_MAX; i++) {
            File f = list.get(i);
            String name = f.getName();
            String sub = rel.length() == 0 ? name : rel + "/" + name;
            sb.append("<li><a href=\"").append(link(sub)).append("\">")
              .append("<i>").append(f.isDirectory() ? "&#128193;" : icon(name)).append("</i>")
              .append("<b>").append(esc(name)).append("</b>")
              .append("<s>").append(f.isDirectory() ? "" : size(f.length()))
              .append(" ").append(f.isDirectory() ? "" : fmt.format(new Date(f.lastModified())))
              .append("</s></a></li>");
        }
        sb.append("</ul><footer>")
          .append(esc(L.t("只能看，不能改、不能传、不能删。关掉手机上的共享后这个地址立即失效。",
                  "View only — no uploads, no edits, no deletes. This link dies the moment you stop the share.")))
          .append("</footer></body></html>");

        byte[] body = sb.toString().getBytes(StandardCharsets.UTF_8);
        StringBuilder hd = new StringBuilder(320);
        hd.append("HTTP/1.1 200 OK\r\n")
          .append("Content-Type: text/html; charset=utf-8\r\n")
          .append("Content-Length: ").append(body.length).append("\r\n")
          .append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
          .append("X-Content-Type-Options: nosniff\r\n")
          .append("X-Frame-Options: DENY\r\n")
          .append("Referrer-Policy: no-referrer\r\n")
          .append("Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'\r\n")
          .append("Connection: close\r\n\r\n");
        out.write(hd.toString().getBytes(StandardCharsets.UTF_8));
        if (!headOnly) out.write(body);
        out.flush();
    }

    /** 链接只用相对路径，页面上不会出现任何绝对地址。 */
    private String link(String rel) {
        StringBuilder sb = new StringBuilder();
        if (rel.length() == 0) {
            sb.append("/t/").append(token).append("/");
            return sb.toString();
        }
        String[] seg = rel.split("/");
        for (int i = 0; i < seg.length; i++) {
            if (i > 0) sb.append('/');
            sb.append(enc(seg[i]));
        }
        return sb.toString();
    }

    private static String icon(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".mp3") || n.endsWith(".flac") || n.endsWith(".m4a") || n.endsWith(".ogg")
                || n.endsWith(".wav") || n.endsWith(".aac")) return "&#127925;";
        if (n.endsWith(".mp4") || n.endsWith(".mkv") || n.endsWith(".mov") || n.endsWith(".webm"))
            return "&#127916;";
        if (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".gif")
                || n.endsWith(".webp") || n.endsWith(".bmp")) return "&#128444;";
        if (n.endsWith(".pdf")) return "&#128196;";
        if (n.endsWith(".zip") || n.endsWith(".rar") || n.endsWith(".7z") || n.endsWith(".tar")
                || n.endsWith(".gz")) return "&#128230;";
        if (n.endsWith(".apk")) return "&#128241;";
        if (n.endsWith(".txt") || n.endsWith(".md") || n.endsWith(".log")) return "&#128221;";
        return "&#128196;";
    }

    // ------------------------------------------------------------ 发文件

    private void sendFile(OutputStream out, File f, String[] head, boolean headOnly) throws IOException {
        long len = f.length();
        String range = header(head, "range");
        long start = 0;
        long end = len - 1;
        boolean partial = false;
        if (range != null && range.startsWith("bytes=") && len > 0) {
            String r = range.substring(6).trim();
            int dash = r.indexOf('-');
            if (dash >= 0) {
                try {
                    String a = r.substring(0, dash).trim();
                    String b = r.substring(dash + 1).trim();
                    if (a.length() == 0) {
                        long n = Long.parseLong(b);
                        start = Math.max(0, len - n);
                        end = len - 1;
                    } else {
                        start = Long.parseLong(a);
                        end = b.length() == 0 ? len - 1 : Math.min(len - 1, Long.parseLong(b));
                    }
                    if (start < 0 || start >= len || end < start) {
                        sendText(out, 416, L.t("范围不对", "Bad range"));
                        return;
                    }
                    partial = true;
                } catch (NumberFormatException e) {
                    start = 0;
                    end = len - 1;
                    partial = false;
                }
            }
        }

        String name = f.getName();
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0 && dot < name.length() - 1) ext = name.substring(dot + 1);
        String mime = FileOp.mime(ext);
        if (mime == null || mime.length() == 0) mime = "application/octet-stream";
        boolean showInline = mime.startsWith("image/") || mime.startsWith("audio/")
                || mime.startsWith("video/") || mime.startsWith("text/") || "application/pdf".equals(mime);

        doing = name;
        StringBuilder hd = new StringBuilder(360);
        hd.append(partial ? "HTTP/1.1 206 Partial Content\r\n" : "HTTP/1.1 200 OK\r\n");
        hd.append("Content-Type: ").append(mime).append("\r\n");
        hd.append("Content-Length: ").append(end - start + 1).append("\r\n");
        hd.append("Accept-Ranges: bytes\r\n");
        if (partial) {
            hd.append("Content-Range: bytes ").append(start).append("-").append(end)
              .append("/").append(len).append("\r\n");
        }
        hd.append("Content-Disposition: ").append(showInline ? "inline" : "attachment")
          .append("; filename*=UTF-8''").append(enc(name)).append("\r\n");
        hd.append("Cache-Control: no-store, no-cache, must-revalidate\r\n");
        hd.append("X-Content-Type-Options: nosniff\r\n");
        hd.append("Referrer-Policy: no-referrer\r\n");
        hd.append("Content-Security-Policy: default-src 'none'\r\n");
        hd.append("Connection: close\r\n\r\n");
        out.write(hd.toString().getBytes(StandardCharsets.UTF_8));

        if (!headOnly) {
            FileInputStream fi = new FileInputStream(f);
            try {
                long skip = start;
                while (skip > 0) {
                    long s = fi.skip(skip);
                    if (s <= 0) break;
                    skip -= s;
                }
                byte[] buf = new byte[16384];
                long left = end - start + 1;
                while (left > 0) {
                    int n = fi.read(buf, 0, (int) Math.min(buf.length, left));
                    if (n < 0) break;
                    out.write(buf, 0, n);
                    left -= n;
                }
            } finally {
                try { fi.close(); } catch (IOException ig) { /* 忽略 */ }
            }
        }
        out.flush();
        doing = "";
    }

    // ------------------------------------------------------------ HTTP 小工具

    private static String[] readHead(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream(512);
        int p1 = -1, p2 = -1, p3 = -1;
        while (bo.size() < MAX_HEAD) {
            int c = in.read();
            if (c < 0) return null;
            bo.write(c);
            if (p1 == '\r' && p2 == '\n' && p3 == '\r' && c == '\n') {
                String s = new String(bo.toByteArray(), StandardCharsets.UTF_8);
                return s.split("\r\n");
            }
            p3 = p2;
            p2 = p1;
            p1 = c;
        }
        return null;
    }

    private static String header(String[] head, String name) {
        if (head == null) return null;
        String k = name.toLowerCase(Locale.ROOT) + ":";
        for (int i = 1; i < head.length; i++) {
            String l = head[i];
            if (l == null) continue;
            if (l.toLowerCase(Locale.ROOT).startsWith(k)) {
                return l.substring(k.length()).trim();
            }
        }
        return null;
    }

    private static void sendText(OutputStream out, int code, String msg) throws IOException {
        String body = "<!doctype html><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<div style=\"font:16px/1.7 -apple-system,'Segoe UI',Roboto,sans-serif;"
                + "padding:40px 24px;color:#1b1d21;text-align:center\">"
                + "<p style=\"font-size:40px;margin:0\">&#128274;</p><p>" + esc(msg) + "</p></div>";
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        String hd = "HTTP/1.1 " + code + " X\r\n"
                + "Content-Type: text/html; charset=utf-8\r\n"
                + "Content-Length: " + b.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "X-Content-Type-Options: nosniff\r\n"
                + "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'\r\n"
                + "Connection: close\r\n\r\n";
        out.write(hd.getBytes(StandardCharsets.UTF_8));
        out.write(b);
        out.flush();
    }

    private static void closeQuietly(Socket s) {
        if (s == null) return;
        try { s.close(); } catch (IOException ig) { /* 忽略 */ }
    }

    /** HTML 转义。文件名里什么字符都可能有。 */
    private static String esc(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                case '\'': sb.append("&#39;"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 把一段文字编码成 URL 里的样子（空格用 %20，不用 +）。 */
    private static String enc(String s) {
        StringBuilder sb = new StringBuilder();
        byte[] b;
        try {
            b = s.getBytes("UTF-8");
        } catch (IOException e) {
            return "";
        }
        for (int i = 0; i < b.length; i++) {
            int v = b[i] & 0xFF;
            if ((v >= 'a' && v <= 'z') || (v >= 'A' && v <= 'Z') || (v >= '0' && v <= '9')
                    || v == '-' || v == '_' || v == '.' || v == '~') {
                sb.append((char) v);
            } else {
                sb.append('%').append(HEX[v >> 4]).append(HEX[v & 0xF]);
            }
        }
        return sb.toString();
    }

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    /** 只解 %XX，不把 + 变空格（文件名里的 + 是真字符）。 */
    private static String pct(String s) {
        if (s == null) return "";
        if (s.indexOf('%') < 0) return s;
        ByteArrayOutputStream bo = new ByteArrayOutputStream(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%' && i + 2 < s.length()) {
                int hi = Character.digit(s.charAt(i + 1), 16);
                int lo = Character.digit(s.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) {
                    bo.write((hi << 4) | lo);
                    i += 2;
                    continue;
                }
            }
            byte[] b = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
            bo.write(b, 0, b.length);
        }
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String size(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format(Locale.US, "%.0f KB", n / 1024.0);
        if (n < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", n / 1048576.0);
        return String.format(Locale.US, "%.2f GB", n / 1073741824.0);
    }

    /** 8 位一次性口令，去掉容易看错的 0/o/1/l/i。 */
    private static String newToken() {
        String ab = "abcdefghjkmnpqrstuvwxyz23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder(8);
        for (int i = 0; i < 8; i++) sb.append(ab.charAt(r.nextInt(ab.length())));
        return sb.toString();
    }

    /** 口令比对，长度先比，内容用等时比较。 */
    public boolean tokenMatches(String s) {
        if (s == null) return false;
        return MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),
                s.getBytes(StandardCharsets.UTF_8));
    }
}
