package com.jack.tvbilliards;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.util.SparseArray;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 手机当手柄（每个游戏里都有一份一样的，由 common/PhonePad.java.tmpl + common/phonepad.html 生成，别手改）。
 * 电视上起一个很小的 HTTP + WebSocket 服务（端口 8765），手机和电视连同一个 Wi-Fi，
 * 用手机浏览器打开 http://电视IP:8765 就是一个手柄页面；按键被转成真正的 KeyEvent 发给当前的 Activity，
 * 所以所有游戏不用改代码。不同游戏是不同进程：前台游戏暂停时关掉服务、新的前台游戏再打开，手机网页会自动重连。
 */
final class PhonePad {
    static final int PORT = 8765;
    private static final String PAGE = "<!doctype html>\n"
            + "<meta charset=\"utf-8\">\n"
            + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover\">\n"
            + "<title>手机手柄</title>\n"
            + "<style>\n"
            + "*{box-sizing:border-box;-webkit-tap-highlight-color:transparent;-webkit-user-select:none;user-select:none;-webkit-touch-callout:none;touch-action:none}\n"
            + "html,body{margin:0;height:100%;background:#1f2340;color:#fff;font-family:-apple-system,\"PingFang SC\",\"Microsoft YaHei\",sans-serif;overflow:hidden}\n"
            + "#top{position:fixed;top:0;left:0;right:0;padding:calc(10px + env(safe-area-inset-top)) 16px 10px;display:flex;justify-content:space-between;font-size:15px;z-index:2}\n"
            + "#st::before{content:\"● \";color:#ff8a65}\n"
            + "#st.ok::before{color:#6ee07a}\n"
            + "#g{opacity:.8}\n"
            + "#pad{position:absolute;inset:0;display:flex;align-items:center;justify-content:space-evenly;padding:48px 14px 14px}\n"
            + "@media (orientation:portrait){#pad{flex-direction:column;padding-top:56px}}\n"
            + "#dp{display:grid;grid-template:repeat(3,1fr)/repeat(3,1fr);gap:8px;width:min(52vw,320px,62vh);aspect-ratio:1}\n"
            + "@media (orientation:portrait){#dp{width:min(78vw,340px)}}\n"
            + ".b{border-radius:20px;background:#3a4080;display:flex;align-items:center;justify-content:center;font-size:30px;font-weight:700;box-shadow:0 6px 0 #262a58;transition:transform .05s;position:relative}\n"
            + ".b.on{transform:translateY(5px);box-shadow:0 1px 0 #262a58;background:#6670e8}\n"
            + "#dp .b[data-k=U]{grid-area:1/2}\n"
            + "#dp .b[data-k=L]{grid-area:2/1}\n"
            + "#dp .b[data-k=R]{grid-area:2/3}\n"
            + "#dp .b[data-k=D]{grid-area:3/2}\n"
            + "#dp .c{grid-area:2/2;background:#2b3066;box-shadow:none;pointer-events:none;border-radius:50%}\n"
            + "#ab{display:flex;gap:22px;align-items:center}\n"
            + "#ab .b{border-radius:50%;width:min(24vw,130px,28vh);aspect-ratio:1;font-size:26px;background:#d4506e;box-shadow:0 6px 0 #8e2f47}\n"
            + "#ab .b.on{background:#ff7a97;box-shadow:0 1px 0 #8e2f47}\n"
            + "#ab .b[data-k=B]{width:min(18vw,100px,22vh);background:#e0a43a;box-shadow:0 6px 0 #956b1d;margin-top:40px}\n"
            + "#ab .b[data-k=B].on{background:#ffc863;box-shadow:0 1px 0 #956b1d}\n"
            + "@media (orientation:portrait){#ab .b{width:min(30vw,140px)}#ab .b[data-k=B]{width:min(22vw,104px)}}\n"
            + "</style>\n"
            + "<div id=\"top\"><span id=\"st\">连接中…</span><span id=\"g\"></span></div>\n"
            + "<div id=\"pad\">\n"
            + "<div id=\"dp\">\n"
            + "<div class=\"b\" data-k=\"U\">▲</div>\n"
            + "<div class=\"b\" data-k=\"L\">◀</div>\n"
            + "<div class=\"c\"></div>\n"
            + "<div class=\"b\" data-k=\"R\">▶</div>\n"
            + "<div class=\"b\" data-k=\"D\">▼</div>\n"
            + "</div>\n"
            + "<div id=\"ab\">\n"
            + "<div class=\"b\" data-k=\"B\">返回</div>\n"
            + "<div class=\"b\" data-k=\"A\">OK</div>\n"
            + "</div>\n"
            + "</div>\n"
            + "<script>\n"
            + "var ws, st = document.getElementById('st'), g = document.getElementById('g');\n"
            + "function conn() {\n"
            + "ws = new WebSocket('ws://' + location.host + '/ws');\n"
            + "ws.onopen = function () { st.className = 'ok'; st.textContent = '已连接'; };\n"
            + "ws.onmessage = function (e) { if (e.data.indexOf('hello:') === 0) g.textContent = e.data.substr(6); };\n"
            + "ws.onclose = function () { st.className = ''; st.textContent = '连接中…'; g.textContent = ''; setTimeout(conn, 800); };\n"
            + "ws.onerror = function () { try { ws.close(); } catch (x) {} };\n"
            + "}\n"
            + "conn();\n"
            + "setInterval(function () { if (ws && ws.readyState === 1) ws.send('p'); }, 4000);\n"
            + "function send(s) { if (ws && ws.readyState === 1) ws.send(s); }\n"
            + "var btns = document.querySelectorAll('.b');\n"
            + "function releaseAll() { for (var i = 0; i < btns.length; i++) if (btns[i].classList.contains('on')) { btns[i].classList.remove('on'); send('u' + btns[i].getAttribute('data-k')); } }\n"
            + "Array.prototype.forEach.call(btns, function (b) {\n"
            + "var k = b.getAttribute('data-k');\n"
            + "function dn(e) { e.preventDefault(); if (b.classList.contains('on')) return; b.classList.add('on'); send('d' + k); if (navigator.vibrate) navigator.vibrate(10); }\n"
            + "function up(e) { e.preventDefault(); if (!b.classList.contains('on')) return; b.classList.remove('on'); send('u' + k); }\n"
            + "b.addEventListener('pointerdown', dn);\n"
            + "b.addEventListener('pointerup', up);\n"
            + "b.addEventListener('pointercancel', up);\n"
            + "b.addEventListener('pointerleave', up);\n"
            + "b.addEventListener('contextmenu', function (e) { e.preventDefault(); });\n"
            + "});\n"
            + "document.addEventListener('visibilitychange', function () { if (document.hidden) releaseAll(); });\n"
            + "window.addEventListener('blur', releaseAll);\n"
            + "document.addEventListener('gesturestart', function (e) { e.preventDefault(); });\n"
            + "</script>\n";
    private static final String GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final List<Conn> CONNS = Collections.synchronizedList(new ArrayList<Conn>());
    private static final SparseArray<Rep> REPS = new SparseArray<Rep>();
    private static Activity cur;
    private static boolean running;
    private static int gen;
    private static ServerSocket server;
    /** 手机连上或断开时在主线程回调（游戏盒子用来刷新“已连接 N 台”） */
    static Runnable onChange;

    private PhonePad() { }

    static synchronized void start(Activity a) {
        cur = a;
        if (running) return;
        running = true;
        final int myGen = ++gen;
        Thread t = new Thread(new Runnable() {
            @Override public void run() { serve(myGen); }
        }, "phonepad-accept");
        t.setDaemon(true);
        t.start();
    }

    static synchronized void stop() {
        running = false;
        gen++;
        cur = null;
        try { if (server != null) server.close(); } catch (IOException ignored) { }
        server = null;
        List<Conn> copy;
        synchronized (CONNS) { copy = new ArrayList<Conn>(CONNS); }
        for (Conn c : copy) c.close();
        H.post(new Runnable() {
            @Override public void run() { releaseAll(); }
        });
    }

    static int clients() { return CONNS.size(); }

    /** 手机要打开的网址；没连上 Wi-Fi 返回空字符串。 */
    static String url() {
        String ip = ip();
        return ip.length() == 0 ? "" : "http://" + ip + ":" + PORT;
    }

    static String ip() {
        String best = "";
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            while (nis != null && nis.hasMoreElements()) {
                NetworkInterface ni = nis.nextElement();
                if (ni.isLoopback() || !ni.isUp()) continue;
                Enumeration<InetAddress> as = ni.getInetAddresses();
                while (as.hasMoreElements()) {
                    InetAddress ad = as.nextElement();
                    if (!(ad instanceof Inet4Address) || !ad.isSiteLocalAddress()) continue;
                    String n = ni.getName();
                    if (n.startsWith("wlan") || n.startsWith("eth")) return ad.getHostAddress();
                    if (best.length() == 0) best = ad.getHostAddress();
                }
            }
        } catch (Exception ignored) { }
        return best;
    }

    // ───────── 服务 ─────────

    private static void serve(int myGen) {
        ServerSocket s = null;
        while (alive(myGen)) {
            try {
                s = new ServerSocket();
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(PORT));
                break;
            } catch (IOException e) {
                try { if (s != null) s.close(); } catch (IOException ignored) { }
                s = null;
                try { Thread.sleep(400); } catch (InterruptedException ignored) { }
            }
        }
        if (s == null) return;
        synchronized (PhonePad.class) {
            if (!alive(myGen)) { try { s.close(); } catch (IOException ignored) { } return; }
            server = s;
        }
        while (alive(myGen)) {
            try {
                final Socket c = s.accept();
                Thread t = new Thread(new Runnable() {
                    @Override public void run() { new Conn(c).run(); }
                }, "phonepad-conn");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                break;
            }
        }
        try { s.close(); } catch (IOException ignored) { }
    }

    private static synchronized boolean alive(int myGen) { return running && gen == myGen; }

    private static final class Conn {
        final Socket sock;
        OutputStream out;
        final Set<Integer> held = new HashSet<Integer>();

        Conn(Socket s) { sock = s; }

        void close() { try { sock.close(); } catch (IOException ignored) { } }

        void run() {
            boolean ws = false;
            try {
                sock.setTcpNoDelay(true);
                sock.setSoTimeout(15000);
                InputStream in = sock.getInputStream();
                out = sock.getOutputStream();
                String head = readHead(in);
                if (head == null) return;
                String[] lines = head.split("\r\n");
                String[] rl = lines[0].split(" ");
                String key = null;
                for (int i = 1; i < lines.length; i++) {
                    int c = lines[i].indexOf(':');
                    if (c > 0 && lines[i].substring(0, c).trim().equalsIgnoreCase("sec-websocket-key")) key = lines[i].substring(c + 1).trim();
                }
                String path = rl.length > 1 ? rl[1] : "/";
                if (key != null && path.startsWith("/ws")) {
                    MessageDigest md = MessageDigest.getInstance("SHA-1");
                    String acc = Base64.encodeToString(md.digest((key + GUID).getBytes("UTF-8")), Base64.NO_WRAP);
                    write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                            + "Sec-WebSocket-Accept: " + acc + "\r\n\r\n").getBytes("US-ASCII"));
                    ws = true;
                    CONNS.add(this);
                    joined();
                    sendText("hello:" + label());
                    frames(in);
                } else if (path.equals("/") || path.startsWith("/?") || path.startsWith("/index")) {
                    byte[] b = PAGE.getBytes("UTF-8");
                    write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\n"
                            + "Content-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));
                    write(b);
                } else {
                    write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes("US-ASCII"));
                }
            } catch (Exception ignored) {
                // 手机断开、超时都当作正常结束
            } finally {
                close();
                if (ws) {
                    CONNS.remove(this);
                    final Set<Integer> rel;
                    synchronized (held) { rel = new HashSet<Integer>(held); held.clear(); }
                    H.post(new Runnable() {
                        @Override public void run() {
                            for (int code : rel) release(code);
                            changed();
                        }
                    });
                }
            }
        }

        private String readHead(InputStream in) throws IOException {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            int state = 0, b;
            while (bo.size() < 8192 && (b = in.read()) >= 0) {
                bo.write(b);
                if ((b == '\r' && (state == 0 || state == 2)) || (b == '\n' && (state == 1 || state == 3))) state++;
                else state = b == '\r' ? 1 : 0;
                if (state == 4) return new String(bo.toByteArray(), "ISO-8859-1");
            }
            return null;
        }

        private void frames(InputStream in) throws IOException {
            while (true) {
                int b0 = in.read(), b1 = in.read();
                if (b0 < 0 || b1 < 0) return;
                int op = b0 & 0x0F;
                boolean masked = (b1 & 0x80) != 0;
                long len = b1 & 0x7F;
                if (len == 126) len = (in.read() << 8) | in.read();
                else if (len == 127) { len = 0; for (int i = 0; i < 8; i++) len = (len << 8) | in.read(); }
                if (len > 4096) return;
                byte[] mk = new byte[4];
                if (masked) readFully(in, mk);
                byte[] p = new byte[(int) len];
                readFully(in, p);
                if (masked) for (int i = 0; i < p.length; i++) p[i] ^= mk[i & 3];
                if (op == 8) return;
                if (op == 9) { sendFrame(0x8A, p); continue; }
                if (op == 1) message(new String(p, "UTF-8"));
            }
        }

        private void readFully(InputStream in, byte[] b) throws IOException {
            int n = 0;
            while (n < b.length) {
                int r = in.read(b, n, b.length - n);
                if (r < 0) throw new IOException("eof");
                n += r;
            }
        }

        private void message(String m) {
            if (m.length() != 2) return;
            final int code = keyOf(m.charAt(1));
            if (code == 0) return;
            if (m.charAt(0) == 'd') {
                synchronized (held) { held.add(code); }
                H.post(new Runnable() { @Override public void run() { press(code); } });
            } else if (m.charAt(0) == 'u') {
                synchronized (held) { held.remove(code); }
                H.post(new Runnable() { @Override public void run() { release(code); } });
            }
        }

        synchronized void write(byte[] b) throws IOException { out.write(b); out.flush(); }

        void sendText(String s) throws IOException { sendFrame(0x81, s.getBytes("UTF-8")); }

        void sendFrame(int first, byte[] p) throws IOException {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            bo.write(first);
            if (p.length < 126) bo.write(p.length);
            else { bo.write(126); bo.write(p.length >> 8); bo.write(p.length & 0xFF); }
            bo.write(p, 0, p.length);
            write(bo.toByteArray());
        }
    }

    private static int keyOf(char c) {
        switch (c) {
            case 'U': return KeyEvent.KEYCODE_DPAD_UP;
            case 'D': return KeyEvent.KEYCODE_DPAD_DOWN;
            case 'L': return KeyEvent.KEYCODE_DPAD_LEFT;
            case 'R': return KeyEvent.KEYCODE_DPAD_RIGHT;
            case 'A': return KeyEvent.KEYCODE_DPAD_CENTER;
            case 'B': return KeyEvent.KEYCODE_BACK;
            default: return 0;
        }
    }

    private static String label() {
        Activity a = cur;
        if (a == null) return "";
        try { return a.getApplicationInfo().loadLabel(a.getPackageManager()).toString(); } catch (Exception e) { return ""; }
    }

    // ───────── 在主线程把按键交给 Activity ─────────

    private static final class Rep implements Runnable {
        final int code;
        int n;
        Rep(int c) { code = c; }
        @Override public void run() {
            n++;
            fire(KeyEvent.ACTION_DOWN, code, n);
            H.postDelayed(this, 80);
        }
    }

    private static void press(int code) {
        if (REPS.get(code) != null) return;
        fire(KeyEvent.ACTION_DOWN, code, 0);
        Rep r = new Rep(code);
        REPS.put(code, r);
        H.postDelayed(r, 420);   // 和遥控器一样：按住一会儿才开始连发
    }

    private static void release(int code) {
        Rep r = REPS.get(code);
        if (r == null) return;
        H.removeCallbacks(r);
        REPS.remove(code);
        fire(KeyEvent.ACTION_UP, code, 0);
    }

    private static void releaseAll() {
        for (int i = REPS.size() - 1; i >= 0; i--) release(REPS.keyAt(i));
    }

    private static void fire(int action, int code, int repeat) {
        Activity a = cur;
        if (a == null) return;
        long now = SystemClock.uptimeMillis();
        KeyEvent e = new KeyEvent(now, now, action, code, repeat);
        e.setSource(InputDevice.SOURCE_KEYBOARD);
        a.dispatchKeyEvent(e);
    }

    private static void joined() {
        H.post(new Runnable() {
            @Override public void run() {
                Activity a = cur;
                if (a != null && onChange == null) Toast.makeText(a.getApplicationContext(), "手机手柄已连接", Toast.LENGTH_SHORT).show();
                changed();
            }
        });
    }

    private static void changed() {
        Runnable r = onChange;
        if (r != null) r.run();
    }
}
