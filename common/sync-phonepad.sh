#!/bin/sh
# 把手机手柄（common/PhonePad.java.tmpl + phonepad.html）生成到每个游戏和游戏盒子 tvgames，
# 并保证每个 AndroidManifest.xml 里有 INTERNET 权限。用法：sh common/sync-phonepad.sh [目录...]，不带参数就是全部。
cd "$(dirname "$0")/.."
python3 - "$@" <<'PY'
import glob, os, re, sys
html = open('common/phonepad.html', encoding='utf-8').read()
parts = []
for line in html.splitlines():
    line = line.strip()
    if not line:
        continue
    esc = line.replace('\\', '\\\\').replace('"', '\\"')
    parts.append('"' + esc + '\\n"')
page = ('\n            + '.join(parts))
tmpl = open('common/PhonePad.java.tmpl', encoding='utf-8').read().replace('__PAGE__', page)
dirs = sys.argv[1:] or sorted(d.rstrip('/') for d in glob.glob('tv*/'))
for d in dirs:
    d = d.rstrip('/')
    pkg = 'com.jack.' + d
    src = 'src/com/jack/' + d
    if not os.path.isdir(os.path.join(d, src)):
        continue
    open(os.path.join(d, src, 'PhonePad.java'), 'w', encoding='utf-8').write(tmpl.replace('__PKG__', pkg))
    if d == 'tvgames':
        qr = open('common/Qr.java.tmpl', encoding='utf-8').read().replace('__PKG__', pkg)
        open(os.path.join(d, src, 'Qr.java'), 'w', encoding='utf-8').write(qr)
    mp = os.path.join(d, 'AndroidManifest.xml')
    m = open(mp, encoding='utf-8').read()
    if 'android.permission.INTERNET' not in m:
        m = m.replace('<uses-feature android:name="android.software.leanback"',
                      '<uses-permission android:name="android.permission.INTERNET" />\n    <uses-feature android:name="android.software.leanback"', 1)
        open(mp, 'w', encoding='utf-8').write(m)
PY
