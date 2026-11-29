package com.jack.tvaquarium;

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
            + "html,body{--h:1vh;--w:1vw;margin:0;height:100%;background:#0f1226;color:#fff;font-family:-apple-system,\"PingFang SC\",\"Microsoft YaHei\",sans-serif;overflow:hidden}\n"
            + "#pad{position:fixed;left:0;top:0;width:100vw;height:100vh;background:radial-gradient(ellipse at 50% 0%,#343b78 0%,#1d2148 55%,#12152f 100%);overflow:hidden}\n"
            + "@media (orientation:portrait){#pad{width:100vh;height:100vw;transform-origin:0 0;transform:translateX(100vw) rotate(90deg);--h:1vw;--w:1vh}}\n"
            + "/* 手柄外壳：左右两个握把 + 中间面板 */\n"
            + ".shell{position:absolute;border-radius:50%;background:radial-gradient(circle at 40% 30%,#4a52a0 0%,#353c80 45%,#262b62 100%);box-shadow:0 calc(2.4*var(--h)) calc(5*var(--h)) rgba(0,0,0,.55),inset 0 calc(1*var(--h)) calc(1.6*var(--h)) rgba(255,255,255,.18),inset 0 calc(-1.4*var(--h)) calc(2.4*var(--h)) rgba(0,0,0,.35)}\n"
            + "#gl{left:calc(-4*var(--w));top:calc(14*var(--h));width:calc(46*var(--w));height:calc(96*var(--h))}\n"
            + "#gr{right:calc(-4*var(--w));top:calc(14*var(--h));width:calc(46*var(--w));height:calc(96*var(--h))}\n"
            + "#plate{position:absolute;left:calc(38*var(--w));right:calc(38*var(--w));top:calc(40*var(--h));height:calc(30*var(--h));border-radius:calc(8*var(--h));background:linear-gradient(#2e3470,#232858);box-shadow:inset 0 calc(.6*var(--h)) calc(1*var(--h)) rgba(255,255,255,.12),inset 0 calc(-.8*var(--h)) calc(1.6*var(--h)) rgba(0,0,0,.4)}\n"
            + "/* 状态灯 */\n"
            + "#st{position:absolute;top:calc(3*var(--h));left:50%;transform:translateX(-50%);font-size:max(13px,calc(3.2*var(--h)));white-space:nowrap;padding:calc(1*var(--h)) calc(3*var(--h));border-radius:calc(5*var(--h));background:rgba(0,0,0,.28);box-shadow:inset 0 calc(.3*var(--h)) calc(.6*var(--h)) rgba(0,0,0,.5),0 calc(.2*var(--h)) 0 rgba(255,255,255,.08);display:flex;align-items:center;gap:calc(1.4*var(--h))}\n"
            + "#st i{width:calc(2.2*var(--h));height:calc(2.2*var(--h));border-radius:50%;background:#ff8a65;box-shadow:0 0 calc(1.6*var(--h)) #ff8a65;animation:blink 1s infinite}\n"
            + "#st.ok i{background:#6ee07a;box-shadow:0 0 calc(1.8*var(--h)) #6ee07a;animation:glow 2.4s ease-in-out infinite}\n"
            + "@keyframes blink{50%{opacity:.25}}\n"
            + "@keyframes glow{50%{box-shadow:0 0 calc(3.4*var(--h)) #6ee07a}}\n"
            + "#g{opacity:.7}\n"
            + "#me{display:none;min-width:calc(6*var(--h));padding:calc(.5*var(--h)) calc(1.4*var(--h));border-radius:calc(3*var(--h));font-size:max(13px,calc(3.4*var(--h)));font-weight:900;text-align:center;background:var(--pc,#5BB8EA);box-shadow:0 calc(.4*var(--h)) 0 rgba(0,0,0,.35),inset 0 calc(.3*var(--h)) calc(.5*var(--h)) rgba(255,255,255,.4);text-shadow:0 1px 0 rgba(0,0,0,.3)}\n"
            + "#me.on{display:block;animation:pop .5s cubic-bezier(.3,1.8,.5,1)}\n"
            + "@keyframes pop{from{transform:scale(.3)}}\n"
            + "#pad::after{content:'';position:absolute;inset:0;pointer-events:none;box-shadow:inset 0 0 0 calc(.9*var(--h)) var(--pc,transparent);opacity:.55;border-radius:calc(2*var(--h))}\n"
            + "/* 通用的立体按键：渐变面 + 底部厚度 + 投影；按下时下沉、厚度变薄，松开带一点回弹 */\n"
            + ".k{position:absolute;display:flex;align-items:center;justify-content:center;color:#fff;font-weight:800;line-height:1;\n"
            + "--c1:#6e78e8;--c2:#4a53c4;--c3:#2f3690;--edge:#1f2468;\n"
            + "background:radial-gradient(circle at 35% 26%,var(--c1) 0%,var(--c2) 48%,var(--c3) 100%);\n"
            + "box-shadow:0 calc(1.3*var(--h)) 0 var(--edge),0 calc(2.2*var(--h)) calc(2.6*var(--h)) rgba(0,0,0,.5),inset 0 calc(.5*var(--h)) calc(.8*var(--h)) rgba(255,255,255,.4),inset 0 calc(-.7*var(--h)) calc(1.2*var(--h)) rgba(0,0,0,.28);\n"
            + "text-shadow:0 calc(-.15*var(--h)) 0 rgba(0,0,0,.35),0 calc(.2*var(--h)) calc(.4*var(--h)) rgba(0,0,0,.3);\n"
            + "transition:transform .22s cubic-bezier(.3,1.7,.5,1),box-shadow .22s cubic-bezier(.3,1.7,.5,1),filter .2s;overflow:visible}\n"
            + ".k.on{transform:translateY(calc(1.1*var(--h))) scale(.96);filter:brightness(1.18) saturate(1.1);\n"
            + "box-shadow:0 calc(.2*var(--h)) 0 var(--edge),0 calc(.6*var(--h)) calc(1*var(--h)) rgba(0,0,0,.45),inset 0 calc(.9*var(--h)) calc(1.4*var(--h)) rgba(0,0,0,.28),inset 0 calc(-.3*var(--h)) calc(.6*var(--h)) rgba(255,255,255,.15);\n"
            + "transition:transform .05s ease-out,box-shadow .05s ease-out,filter .05s}\n"
            + "/* 按下时的水波和外圈光环 */\n"
            + ".rip{position:absolute;left:50%;top:50%;width:100%;height:100%;margin:-50% 0 0 -50%;border-radius:50%;pointer-events:none;background:radial-gradient(circle,rgba(255,255,255,.55) 0%,rgba(255,255,255,0) 70%);animation:rip .45s ease-out forwards}\n"
            + "@keyframes rip{from{transform:scale(.2);opacity:1}to{transform:scale(1.6);opacity:0}}\n"
            + ".ring{position:absolute;inset:calc(-1*var(--h));border-radius:inherit;pointer-events:none;border:calc(.6*var(--h)) solid var(--c1);animation:ring .5s ease-out forwards}\n"
            + "@keyframes ring{from{transform:scale(.9);opacity:.9}to{transform:scale(1.35);opacity:0}}\n"
            + "/* 按键底座（凹槽） */\n"
            + ".well{position:absolute;border-radius:50%;background:radial-gradient(circle at 50% 60%,#14183a 0%,#1d2250 70%,#262c64 100%);box-shadow:inset 0 calc(.8*var(--h)) calc(1.4*var(--h)) rgba(0,0,0,.6),0 calc(.3*var(--h)) 0 rgba(255,255,255,.08)}\n"
            + "/* 肩键 */\n"
            + ".sh{top:calc(-3*var(--h));width:calc(22*var(--w));height:calc(15*var(--h));border-radius:0 0 calc(5*var(--h)) calc(5*var(--h));padding-top:calc(3*var(--h));font-size:max(14px,calc(4.2*var(--h)));--c1:#5d66c9;--c2:#454db0;--c3:#323882;--edge:#1c2058}\n"
            + "#l1{left:calc(6*var(--w))}\n"
            + "#r1{right:calc(6*var(--w))}\n"
            + "/* 十字键：整块会朝按下的方向翘起来 */\n"
            + "#dpw{position:absolute;left:calc(8*var(--w));top:50%;margin-top:calc(-19*var(--h));width:calc(38*var(--h));height:calc(38*var(--h))}\n"
            + "#dpw .well{inset:0}\n"
            + "#dp{position:absolute;inset:calc(2.5*var(--h));transform-style:preserve-3d;transition:transform .25s cubic-bezier(.3,1.7,.5,1)}\n"
            + "#dp.t{transition:transform .06s ease-out}\n"
            + "#dp .h,#dp .v{position:absolute;border-radius:calc(2.2*var(--h))}\n"
            + "#dp .h{left:0;top:33%;width:100%;height:34%}\n"
            + "#dp .v{left:33%;top:0;width:34%;height:100%}\n"
            + "#dp .h,#dp .v{background:linear-gradient(160deg,#6a74e2 0%,#4a53c4 50%,#343b98 100%);box-shadow:0 calc(1.3*var(--h)) 0 #1f2468,0 calc(2.2*var(--h)) calc(2.6*var(--h)) rgba(0,0,0,.5),inset 0 calc(.5*var(--h)) calc(.8*var(--h)) rgba(255,255,255,.35)}\n"
            + "#dp .v{box-shadow:0 calc(1.3*var(--h)) 0 #1f2468,inset 0 calc(.5*var(--h)) calc(.8*var(--h)) rgba(255,255,255,.35)}\n"
            + "#dp .ctr{position:absolute;left:39%;top:39%;width:22%;height:22%;border-radius:50%;background:radial-gradient(circle at 50% 40%,#3a419e,#2a3080);box-shadow:inset 0 calc(.5*var(--h)) calc(.9*var(--h)) rgba(0,0,0,.45)}\n"
            + "#dp b{position:absolute;font-size:max(14px,calc(4.4*var(--h)));color:#dfe3ff;font-weight:400;pointer-events:none;text-shadow:0 calc(-.15*var(--h)) 0 rgba(0,0,0,.4);transition:transform .15s,color .15s}\n"
            + "#dp b.U{left:50%;top:6%;transform:translateX(-50%)}\n"
            + "#dp b.D{left:50%;bottom:6%;transform:translateX(-50%)}\n"
            + "#dp b.L{left:6%;top:50%;transform:translateY(-50%)}\n"
            + "#dp b.R{right:6%;top:50%;transform:translateY(-50%)}\n"
            + "#dp b.on{color:#fff;text-shadow:0 0 calc(1.6*var(--h)) #fff}\n"
            + "#dp u{position:absolute;opacity:0;text-decoration:none;pointer-events:none;border-radius:calc(2*var(--h));background:radial-gradient(circle,rgba(255,255,255,.45),rgba(255,255,255,0) 75%);transition:opacity .2s}\n"
            + "#dp u.on{opacity:1;transition:opacity .04s}\n"
            + "#dp u.U{left:33%;top:0;width:34%;height:36%}\n"
            + "#dp u.D{left:33%;bottom:0;width:34%;height:36%}\n"
            + "#dp u.L{left:0;top:33%;width:36%;height:34%}\n"
            + "#dp u.R{right:0;top:33%;width:36%;height:34%}\n"
            + "/* ABXY */\n"
            + "#fb{position:absolute;right:calc(7*var(--w));top:50%;margin-top:calc(-21*var(--h));width:calc(42*var(--h));height:calc(42*var(--h))}\n"
            + ".fw{position:absolute;width:calc(16*var(--h));height:calc(16*var(--h))}\n"
            + ".fw .well{inset:0}\n"
            + ".f{inset:calc(1.4*var(--h));border-radius:50%;flex-direction:column;font-size:max(18px,calc(5.6*var(--h)))}\n"
            + ".f small{font-size:max(9px,calc(2.1*var(--h)));font-weight:700;margin-top:calc(.5*var(--h));opacity:.92}\n"
            + "#wY{left:50%;top:0;margin-left:calc(-8*var(--h))}\n"
            + "#wX{left:0;top:50%;margin-top:calc(-8*var(--h))}\n"
            + "#wB{right:0;top:50%;margin-top:calc(-8*var(--h))}\n"
            + "#wA{left:50%;bottom:0;margin-left:calc(-8*var(--h))}\n"
            + "#bY{--c1:#ffe08a;--c2:#efbf3f;--c3:#c08f1e;--edge:#8a6410}\n"
            + "#bX{--c1:#8cc4ff;--c2:#3f8de3;--c3:#2a62b0;--edge:#1b437e}\n"
            + "#bB{--c1:#ff9c93;--c2:#e2574f;--c3:#b23a34;--edge:#7e2420}\n"
            + "#bA{--c1:#92eaa8;--c2:#3fb86a;--c3:#2a8a4c;--edge:#1b6235}\n"
            + "/* 选择 / 开始 */\n"
            + ".mid{bottom:calc(12*var(--h));width:calc(12*var(--w));height:calc(7*var(--h));border-radius:calc(4*var(--h));font-size:max(12px,calc(2.9*var(--h)));font-weight:700;--c1:#5a62c2;--c2:#434aa6;--c3:#30367e;--edge:#1c2058}\n"
            + "#sE{left:calc(50% - calc(14*var(--w)))}\n"
            + "#sS{left:calc(50% + calc(2*var(--w)))}\n"
            + "#plate svg{position:absolute;left:50%;top:50%;width:60%;transform:translate(-50%,-50%);opacity:.9;filter:drop-shadow(0 calc(.6*var(--h)) calc(.8*var(--h)) rgba(0,0,0,.4))}\n"
            + "#hint{position:absolute;bottom:calc(3*var(--h));left:0;right:0;text-align:center;font-size:max(10px,calc(2.2*var(--h)));opacity:.4}\n"
            + "</style>\n"
            + "<div id=\"pad\">\n"
            + "<div class=\"shell\" id=\"gl\"></div>\n"
            + "<div class=\"shell\" id=\"gr\"></div>\n"
            + "<div id=\"plate\"><svg viewBox=\"0 0 64 40\" aria-hidden=\"true\"><path d=\"M14 10h36a12 12 0 0 1 11 16l-3 7a6 6 0 0 1-10 1l-3-4H19l-3 4a6 6 0 0 1-10-1l-3-7a12 12 0 0 1 11-16z\" fill=\"#FFC247\" stroke=\"#4A2F2B\" stroke-width=\"2.4\" stroke-linejoin=\"round\"/><circle cx=\"27\" cy=\"20\" r=\"2.2\" fill=\"#4A2F2B\"/><circle cx=\"37\" cy=\"20\" r=\"2.2\" fill=\"#4A2F2B\"/><path d=\"M28.5 25q3.5 3.5 7 0\" fill=\"none\" stroke=\"#4A2F2B\" stroke-width=\"2\" stroke-linecap=\"round\"/></svg></div>\n"
            + "<div id=\"st\"><b id=\"me\">?P</b><i></i><span id=\"sl\">连接中…</span><span id=\"g\"></span></div>\n"
            + "<div class=\"k sh\" id=\"l1\" data-k=\"1\">L1</div>\n"
            + "<div class=\"k sh\" id=\"r1\" data-k=\"2\">R1</div>\n"
            + "<div id=\"dpw\">\n"
            + "<div class=\"well\"></div>\n"
            + "<div id=\"dp\">\n"
            + "<div class=\"h\"></div><div class=\"v\"></div><div class=\"ctr\"></div>\n"
            + "<u class=\"U\"></u><u class=\"D\"></u><u class=\"L\"></u><u class=\"R\"></u>\n"
            + "<b class=\"U\">▲</b><b class=\"D\">▼</b><b class=\"L\">◀</b><b class=\"R\">▶</b>\n"
            + "</div>\n"
            + "</div>\n"
            + "<div id=\"fb\">\n"
            + "<div class=\"fw\" id=\"wY\"><div class=\"well\"></div><div class=\"k f\" id=\"bY\" data-k=\"Y\">Y</div></div>\n"
            + "<div class=\"fw\" id=\"wX\"><div class=\"well\"></div><div class=\"k f\" id=\"bX\" data-k=\"X\">X</div></div>\n"
            + "<div class=\"fw\" id=\"wB\"><div class=\"well\"></div><div class=\"k f\" id=\"bB\" data-k=\"B\">B<small>返回</small></div></div>\n"
            + "<div class=\"fw\" id=\"wA\"><div class=\"well\"></div><div class=\"k f\" id=\"bA\" data-k=\"A\">A<small>确定</small></div></div>\n"
            + "</div>\n"
            + "<div class=\"k mid\" id=\"sE\" data-k=\"E\">选择</div>\n"
            + "<div class=\"k mid\" id=\"sS\" data-k=\"S\">开始</div>\n"
            + "<div id=\"hint\">手机横着拿，像手柄一样用</div>\n"
            + "</div>\n"
            + "<script>\n"
            + "var ws, st = document.getElementById('st'), sl = document.getElementById('sl'), g = document.getElementById('g');\n"
            + "function conn() {\n"
            + "ws = new WebSocket('ws://' + location.host + '/ws');\n"
            + "ws.onopen = function () { st.className = 'ok'; sl.textContent = '已连接'; };\n"
            + "ws.onmessage = function (e) {\n"
            + "if (e.data.indexOf('hello:') === 0) g.textContent = e.data.substr(6);\n"
            + "else if (e.data.indexOf('you:') === 0) setMe(+e.data.substr(4));\n"
            + "};\n"
            + "ws.onclose = function () { st.className = ''; sl.textContent = '连接中…'; g.textContent = ''; document.getElementById('me').className = ''; setTimeout(conn, 800); };\n"
            + "ws.onerror = function () { try { ws.close(); } catch (x) {} };\n"
            + "}\n"
            + "conn();\n"
            + "setInterval(function () { if (ws && ws.readyState === 1) ws.send('p'); }, 4000);\n"
            + "// 几号玩家：1P 蓝、2P 红、3P 绿、4P 黄（页面边框和角标用这个颜色）\n"
            + "var PC = ['#5BB8EA', '#5BB8EA', '#EF5B4D', '#3FB56A', '#E2B53C'];\n"
            + "function setMe(n) {\n"
            + "var me = document.getElementById('me');\n"
            + "me.textContent = n + 'P'; me.className = ''; void me.offsetWidth; me.className = 'on';\n"
            + "document.getElementById('pad').style.setProperty('--pc', PC[n] || PC[1]);\n"
            + "buzz(30); tick(880);\n"
            + "}\n"
            + "function send(s) { if (ws && ws.readyState === 1) ws.send(s); }\n"
            + "// 手感：震动（安卓）+ 很轻的“咔哒”声\n"
            + "var ac = null;\n"
            + "function tick(f) {\n"
            + "try {\n"
            + "if (!ac) ac = new (window.AudioContext || window.webkitAudioContext)();\n"
            + "var o = ac.createOscillator(), gn = ac.createGain(), t = ac.currentTime;\n"
            + "o.type = 'triangle'; o.frequency.setValueAtTime(f, t); o.frequency.exponentialRampToValueAtTime(f * 0.5, t + 0.05);\n"
            + "gn.gain.setValueAtTime(0.07, t); gn.gain.exponentialRampToValueAtTime(0.0001, t + 0.06);\n"
            + "o.connect(gn); gn.connect(ac.destination); o.start(t); o.stop(t + 0.07);\n"
            + "} catch (x) {}\n"
            + "}\n"
            + "function buzz(ms) { if (navigator.vibrate) navigator.vibrate(ms || 12); }\n"
            + "function fx(el) {\n"
            + "var r = document.createElement('span'); r.className = 'rip'; el.appendChild(r);\n"
            + "var g2 = document.createElement('span'); g2.className = 'ring'; el.appendChild(g2);\n"
            + "setTimeout(function () { r.remove(); g2.remove(); }, 520);\n"
            + "}\n"
            + "// 普通按键（ABXY、肩键、选择、开始）：多指可以同时按\n"
            + "var held = {}, PITCH = { A: 660, B: 520, X: 590, Y: 740, '1': 440, '2': 470, E: 400, S: 420 };\n"
            + "function bindBtn(b) {\n"
            + "var k = b.getAttribute('data-k');\n"
            + "function dn(e) { e.preventDefault(); if (held[k]) return; held[k] = 1; b.classList.add('on'); fx(b); send('d' + k); buzz(14); tick(PITCH[k] || 500); }\n"
            + "function up(e) { e.preventDefault(); if (!held[k]) return; held[k] = 0; b.classList.remove('on'); send('u' + k); }\n"
            + "b.addEventListener('pointerdown', dn);\n"
            + "b.addEventListener('pointerup', up);\n"
            + "b.addEventListener('pointercancel', up);\n"
            + "b.addEventListener('pointerleave', up);\n"
            + "}\n"
            + "Array.prototype.forEach.call(document.querySelectorAll('[data-k]'), bindBtn);\n"
            + "// 十字键：一整块触摸区，手指滑到哪个方向就是哪个方向，斜着按是两个键；整块朝按下的方向翘起来\n"
            + "var dp = document.getElementById('dp'), dpw = document.getElementById('dpw'), dirs = { U: 0, D: 0, L: 0, R: 0 }, dpId = -1;\n"
            + "function tilt() {\n"
            + "var rx = (dirs.U ? 12 : 0) - (dirs.D ? 12 : 0), ry = (dirs.R ? 12 : 0) - (dirs.L ? 12 : 0);\n"
            + "var on = rx || ry;\n"
            + "dp.className = on ? 't' : '';\n"
            + "dp.style.transform = 'perspective(' + (dpw.offsetWidth * 2.2) + 'px) rotateX(' + rx + 'deg) rotateY(' + ry + 'deg)' + (on ? ' translateY(' + (dpw.offsetHeight * 0.012) + 'px)' : '');\n"
            + "}\n"
            + "function setDirs(n) {\n"
            + "var changed = false;\n"
            + "for (var k in dirs) {\n"
            + "if (n[k] && !dirs[k]) { send('d' + k); buzz(10); tick(560); dp.querySelector('u.' + k).classList.add('on'); dp.querySelector('b.' + k).classList.add('on'); changed = true; }\n"
            + "if (!n[k] && dirs[k]) { send('u' + k); dp.querySelector('u.' + k).classList.remove('on'); dp.querySelector('b.' + k).classList.remove('on'); changed = true; }\n"
            + "dirs[k] = n[k] ? 1 : 0;\n"
            + "}\n"
            + "if (changed) tilt();\n"
            + "}\n"
            + "function dpMove(e) {\n"
            + "var r = dpw.getBoundingClientRect(), cx, cy;\n"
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
            + "dpw.addEventListener('pointerdown', function (e) { e.preventDefault(); if (dpId >= 0) return; dpId = e.pointerId; try { dpw.setPointerCapture(dpId); } catch (x) {} dpMove(e); });\n"
            + "dpw.addEventListener('pointermove', function (e) { if (e.pointerId === dpId) { e.preventDefault(); dpMove(e); } });\n"
            + "function dpEnd(e) { if (e.pointerId === dpId) { dpId = -1; setDirs({ U: 0, D: 0, L: 0, R: 0 }); } }\n"
            + "dpw.addEventListener('pointerup', dpEnd);\n"
            + "dpw.addEventListener('pointercancel', dpEnd);\n"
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
        int player;   // 1～4：1P 当遥控器，2P 及以后当手柄（游戏里的 2P）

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
                    synchronized (CONNS) { player = freeSlot(); CONNS.add(this); }
                    joined();
                    sendText("you:" + player);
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
            int c0 = keyOf(m.charAt(1));
            if (c0 == 0) return;
            final int code = player * 1000 + c0;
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

    /** key = 玩家 × 1000 + 键码。1P 按遥控器的键发；2P 及以后按手柄发（来源是 GAMEPAD，A/B 换成手柄的 A/B 键），游戏里会当成 2P。 */
    private static void fire(int action, int key, int repeat) {
        Activity a = cur;
        if (a == null) return;
        int player = key / 1000, code = key % 1000;
        int source = InputDevice.SOURCE_KEYBOARD;
        if (player >= 2) {
            source = InputDevice.SOURCE_GAMEPAD;
            if (code == KeyEvent.KEYCODE_DPAD_CENTER) code = KeyEvent.KEYCODE_BUTTON_A;
            else if (code == KeyEvent.KEYCODE_BACK) code = KeyEvent.KEYCODE_BUTTON_B;
        }
        long now = SystemClock.uptimeMillis();
        KeyEvent e = new KeyEvent(now, now, action, code, repeat, 0, player >= 2 ? 100 + player : -1, 0, 0, source);
        a.dispatchKeyEvent(e);
    }

    /** 最小的空闲编号（1～4）；都占满了就当 2P。调用时要持有 CONNS 的锁。 */
    private static int freeSlot() {
        for (int n = 1; n <= 4; n++) {
            boolean used = false;
            for (Conn c : CONNS) if (c.player == n) used = true;
            if (!used) return n;
        }
        return 2;
    }

    /** 已连接的手机各是几号，例如 [1, 2]。 */
    static int[] players() {
        synchronized (CONNS) {
            int[] r = new int[CONNS.size()];
            for (int i = 0; i < r.length; i++) r[i] = CONNS.get(i).player;
            return r;
        }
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
