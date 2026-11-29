package com.jack.tvsolitaire;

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
            + "<meta name=\"mobile-web-app-capable\" content=\"yes\">\n"
            + "<meta name=\"apple-mobile-web-app-capable\" content=\"yes\">\n"
            + "<title>手机手柄</title>\n"
            + "<style>\n"
            + "*{box-sizing:border-box;-webkit-tap-highlight-color:transparent;-webkit-user-select:none;user-select:none;-webkit-touch-callout:none;touch-action:none}\n"
            + "html,body{--h:1vh;--w:1vw;margin:0;height:100%;background:#15182f;color:#fff;font-family:-apple-system,\"PingFang SC\",\"Microsoft YaHei\",sans-serif;overflow:hidden}\n"
            + "#pad{position:fixed;left:0;top:0;width:100vw;height:100vh;background:linear-gradient(#262b52,#1a1d3a)}\n"
            + "@media (orientation:portrait){#pad{width:100vh;height:100vw;transform-origin:0 0;transform:translateX(100vw) rotate(90deg);--h:1vw;--w:1vh}}\n"
            + "#st{position:absolute;top:calc(2.5*var(--h));left:50%;transform:translateX(-50%);font-size:max(13px,calc(3.2*var(--h)));opacity:.9;white-space:nowrap}\n"
            + "#st::before{content:\"● \";color:#ff8a65}\n"
            + "#st.ok::before{color:#6ee07a}\n"
            + "#g{margin-left:12px;opacity:.7}\n"
            + "/* 肩键 */\n"
            + ".sh{position:absolute;top:0;width:calc(24*var(--w));height:calc(15*var(--h));background:#3a4080;border-radius:0 0 calc(3*var(--h)) calc(3*var(--h));display:flex;align-items:center;justify-content:center;font-size:max(14px,calc(4*var(--h)));font-weight:700;box-shadow:0 calc(.8*var(--h)) 0 #262a58;color:#c9cdf5}\n"
            + "#l1{left:calc(5*var(--w))}\n"
            + "#r1{right:calc(5*var(--w))}\n"
            + ".sh.on{background:#6670e8;transform:translateY(calc(.6*var(--h)))}\n"
            + "/* 十字键 */\n"
            + "#dp{position:absolute;left:calc(7*var(--w));top:50%;margin-top:calc(-17*var(--h));width:calc(34*var(--h));height:calc(34*var(--h))}\n"
            + "#dp i{position:absolute;background:#3a4080;box-shadow:0 calc(.7*var(--h)) 0 #262a58}\n"
            + "#dp .h{left:0;top:34%;width:100%;height:32%;border-radius:calc(2*var(--h))}\n"
            + "#dp .v{left:34%;top:0;width:32%;height:100%;border-radius:calc(2*var(--h))}\n"
            + "#dp .ctr{left:34%;top:34%;width:32%;height:32%;background:#2d3268;box-shadow:none;border-radius:50%}\n"
            + "#dp b{position:absolute;font-size:max(14px,calc(4.2*var(--h)));color:#c9cdf5;font-weight:400;pointer-events:none}\n"
            + "#dp b.u{left:50%;top:7%;transform:translateX(-50%)}\n"
            + "#dp b.d{left:50%;bottom:7%;transform:translateX(-50%)}\n"
            + "#dp b.l{left:7%;top:50%;transform:translateY(-50%)}\n"
            + "#dp b.r{right:7%;top:50%;transform:translateY(-50%)}\n"
            + "#dp u{position:absolute;background:#6670e8;opacity:0;text-decoration:none;pointer-events:none;border-radius:calc(2*var(--h))}\n"
            + "#dp u.on{opacity:.9}\n"
            + "#dp u.U{left:34%;top:0;width:32%;height:36%}\n"
            + "#dp u.D{left:34%;bottom:0;width:32%;height:36%}\n"
            + "#dp u.L{left:0;top:34%;width:36%;height:32%}\n"
            + "#dp u.R{right:0;top:34%;width:36%;height:32%}\n"
            + "/* ABXY */\n"
            + "#fb{position:absolute;right:calc(6*var(--w));top:50%;margin-top:calc(-19*var(--h));width:calc(38*var(--h));height:calc(38*var(--h))}\n"
            + ".f{position:absolute;width:calc(13*var(--h));height:calc(13*var(--h));border-radius:50%;display:flex;flex-direction:column;align-items:center;justify-content:center;font-size:max(18px,calc(5.2*var(--h)));font-weight:800;line-height:1;box-shadow:0 calc(.8*var(--h)) 0 rgba(0,0,0,.35)}\n"
            + ".f small{font-size:max(9px,calc(2.1*var(--h)));font-weight:600;margin-top:calc(.4*var(--h));opacity:.9}\n"
            + ".f.on{transform:translateY(calc(.7*var(--h)));box-shadow:0 calc(.1*var(--h)) 0 rgba(0,0,0,.35);filter:brightness(1.35)}\n"
            + "#bY{left:50%;top:0;margin-left:calc(-6.5*var(--h));background:#e2b53c}\n"
            + "#bX{left:0;top:50%;margin-top:calc(-6.5*var(--h));background:#3d86e0}\n"
            + "#bB{right:0;top:50%;margin-top:calc(-6.5*var(--h));background:#d9534f}\n"
            + "#bA{left:50%;bottom:0;margin-left:calc(-6.5*var(--h));background:#3fb56a}\n"
            + "/* 选择 / 开始 */\n"
            + ".mid{position:absolute;bottom:calc(9*var(--h));width:calc(15*var(--w));height:calc(7.5*var(--h));border-radius:calc(4*var(--h));background:#3a4080;display:flex;align-items:center;justify-content:center;font-size:max(12px,calc(3*var(--h)));color:#c9cdf5;box-shadow:0 calc(.6*var(--h)) 0 #262a58}\n"
            + "#sE{left:calc(50% - calc(17*var(--w)))}\n"
            + "#sS{left:calc(50% + calc(2*var(--w)))}\n"
            + ".mid.on{background:#6670e8;transform:translateY(calc(.5*var(--h)))}\n"
            + "#hint{position:absolute;bottom:calc(2.4*var(--h));left:0;right:0;text-align:center;font-size:max(10px,calc(2.2*var(--h)));opacity:.4}\n"
            + "</style>\n"
            + "<div id=\"pad\">\n"
            + "<div id=\"st\">连接中…<span id=\"g\"></span></div>\n"
            + "<div class=\"sh\" id=\"l1\" data-k=\"1\">L1</div>\n"
            + "<div class=\"sh\" id=\"r1\" data-k=\"2\">R1</div>\n"
            + "<div id=\"dp\">\n"
            + "<i class=\"h\"></i><i class=\"v\"></i><i class=\"ctr\"></i>\n"
            + "<u class=\"U\"></u><u class=\"D\"></u><u class=\"L\"></u><u class=\"R\"></u>\n"
            + "<b class=\"u\">▲</b><b class=\"d\">▼</b><b class=\"l\">◀</b><b class=\"r\">▶</b>\n"
            + "</div>\n"
            + "<div id=\"fb\">\n"
            + "<div class=\"f\" id=\"bY\" data-k=\"Y\">Y</div>\n"
            + "<div class=\"f\" id=\"bX\" data-k=\"X\">X</div>\n"
            + "<div class=\"f\" id=\"bB\" data-k=\"B\">B<small>返回</small></div>\n"
            + "<div class=\"f\" id=\"bA\" data-k=\"A\">A<small>确定</small></div>\n"
            + "</div>\n"
            + "<div class=\"mid\" id=\"sE\" data-k=\"E\">选择</div>\n"
            + "<div class=\"mid\" id=\"sS\" data-k=\"S\">开始</div>\n"
            + "<div id=\"hint\">手机横着拿，像手柄一样用</div>\n"
            + "</div>\n"
            + "<script>\n"
            + "var ws, st = document.getElementById('st'), g = document.getElementById('g');\n"
            + "function conn() {\n"
            + "ws = new WebSocket('ws://' + location.host + '/ws');\n"
            + "ws.onopen = function () { st.className = 'ok'; st.firstChild.nodeValue = '已连接'; };\n"
            + "ws.onmessage = function (e) { if (e.data.indexOf('hello:') === 0) g.textContent = e.data.substr(6); };\n"
            + "ws.onclose = function () { st.className = ''; st.firstChild.nodeValue = '连接中…'; g.textContent = ''; setTimeout(conn, 800); };\n"
            + "ws.onerror = function () { try { ws.close(); } catch (x) {} };\n"
            + "}\n"
            + "conn();\n"
            + "setInterval(function () { if (ws && ws.readyState === 1) ws.send('p'); }, 4000);\n"
            + "function send(s) { if (ws && ws.readyState === 1) ws.send(s); }\n"
            + "function buzz() { if (navigator.vibrate) navigator.vibrate(10); }\n"
            + "// 普通按键（ABXY、肩键、选择、开始）：多指可以同时按\n"
            + "var held = {};\n"
            + "function bindBtn(b) {\n"
            + "var k = b.getAttribute('data-k');\n"
            + "function dn(e) { e.preventDefault(); if (held[k]) return; held[k] = 1; b.classList.add('on'); send('d' + k); buzz(); }\n"
            + "function up(e) { e.preventDefault(); if (!held[k]) return; held[k] = 0; b.classList.remove('on'); send('u' + k); }\n"
            + "b.addEventListener('pointerdown', dn);\n"
            + "b.addEventListener('pointerup', up);\n"
            + "b.addEventListener('pointercancel', up);\n"
            + "b.addEventListener('pointerleave', up);\n"
            + "}\n"
            + "Array.prototype.forEach.call(document.querySelectorAll('[data-k]'), bindBtn);\n"
            + "// 十字键：一整块触摸区，手指滑到哪个方向就是哪个方向，斜着按是两个键\n"
            + "var dp = document.getElementById('dp'), dirs = { U: 0, D: 0, L: 0, R: 0 }, dpId = -1;\n"
            + "function setDirs(n) {\n"
            + "for (var k in dirs) {\n"
            + "if (n[k] && !dirs[k]) { send('d' + k); buzz(); dp.querySelector('u.' + k).classList.add('on'); }\n"
            + "if (!n[k] && dirs[k]) { send('u' + k); dp.querySelector('u.' + k).classList.remove('on'); }\n"
            + "dirs[k] = n[k] ? 1 : 0;\n"
            + "}\n"
            + "}\n"
            + "function dpMove(e) {\n"
            + "var r = dp.getBoundingClientRect(), cx, cy;\n"
            + "// 竖屏时整个页面转了 90 度，要把触摸点换回手柄自己的坐标\n"
            + "var portrait = window.innerHeight > window.innerWidth;\n"
            + "var px = e.clientX, py = e.clientY;\n"
            + "if (portrait) { var t = px; px = py; py = window.innerWidth - t; var rr = { left: r.top, top: window.innerWidth - r.right, width: r.height, height: r.width }; r = rr; }\n"
            + "cx = r.left + r.width / 2; cy = r.top + r.height / 2;\n"
            + "var dx = (px - cx) / (r.width / 2), dy = (py - cy) / (r.height / 2);\n"
            + "var n = { U: 0, D: 0, L: 0, R: 0 };\n"
            + "if (Math.sqrt(dx * dx + dy * dy) > 0.22) {\n"
            + "var a = Math.atan2(dy, dx) * 180 / Math.PI;     // 右=0，下=90\n"
            + "if (a > -67.5 && a < 67.5) n.R = 1;\n"
            + "if (a > 22.5 && a < 157.5) n.D = 1;\n"
            + "if (a > 112.5 || a < -112.5) n.L = 1;\n"
            + "if (a > -157.5 && a < -22.5) n.U = 1;\n"
            + "}\n"
            + "setDirs(n);\n"
            + "}\n"
            + "dp.addEventListener('pointerdown', function (e) { e.preventDefault(); if (dpId >= 0) return; dpId = e.pointerId; try { dp.setPointerCapture(dpId); } catch (x) {} dpMove(e); });\n"
            + "dp.addEventListener('pointermove', function (e) { if (e.pointerId === dpId) { e.preventDefault(); dpMove(e); } });\n"
            + "function dpEnd(e) { if (e.pointerId === dpId) { dpId = -1; setDirs({ U: 0, D: 0, L: 0, R: 0 }); } }\n"
            + "dp.addEventListener('pointerup', dpEnd);\n"
            + "dp.addEventListener('pointercancel', dpEnd);\n"
            + "function releaseAll() {\n"
            + "setDirs({ U: 0, D: 0, L: 0, R: 0 });\n"
            + "Array.prototype.forEach.call(document.querySelectorAll('[data-k]'), function (b) { var k = b.getAttribute('data-k'); if (held[k]) { held[k] = 0; b.classList.remove('on'); send('u' + k); } });\n"
            + "}\n"
            + "document.addEventListener('visibilitychange', function () { if (document.hidden) releaseAll(); });\n"
            + "window.addEventListener('blur', releaseAll);\n"
            + "document.addEventListener('contextmenu', function (e) { e.preventDefault(); });\n"
            + "document.addEventListener('gesturestart', function (e) { e.preventDefault(); });\n"
            + "// 第一次点屏幕时尝试全屏并锁横屏（安卓 Chrome 支持；iPhone 不支持就靠竖屏时自动转 90 度）\n"
            + "document.addEventListener('pointerdown', function once() {\n"
            + "document.removeEventListener('pointerdown', once);\n"
            + "try {\n"
            + "var el = document.documentElement;\n"
            + "var rq = el.requestFullscreen || el.webkitRequestFullscreen;\n"
            + "if (rq) { var p = rq.call(el); if (p && p.then) p.then(function () { if (screen.orientation && screen.orientation.lock) screen.orientation.lock('landscape').catch(function () {}); }).catch(function () {}); }\n"
            + "} catch (x) {}\n"
            + "});\n"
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
            case 'X': return KeyEvent.KEYCODE_BUTTON_X;
            case 'Y': return KeyEvent.KEYCODE_BUTTON_Y;
            case 'S': return KeyEvent.KEYCODE_BUTTON_START;
            case 'E': return KeyEvent.KEYCODE_BUTTON_SELECT;
            case '1': return KeyEvent.KEYCODE_BUTTON_L1;
            case '2': return KeyEvent.KEYCODE_BUTTON_R1;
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
