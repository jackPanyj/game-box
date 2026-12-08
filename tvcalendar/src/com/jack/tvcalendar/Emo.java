package com.jack.tvcalendar;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.SoftReference;
import java.util.HashMap;
import java.util.HashSet;

/**
 * 手绘的 emoji（每个游戏里都有一份一样的，由 common/Emo.java.tmpl 生成，别手改）。
 * 游戏里写字一律用 Emo.text(c, 字, x, y, paint) 代替 c.drawText：字照常写，字里的 emoji 如果有手绘图
 * （合集包里的 assets/emo/<码位>.webp，见 common/emo/），就画成图，占的位置和系统 emoji 一模一样（排版不变）。
 * 画面风格选了简笔卡通、单独装的游戏（包里没有图）、或者这个 emoji 没画过时，照旧用系统 emoji。
 * 描边那一遍（Paint 是 STROKE）只空出位置不画图，免得图被画两遍。
 */
final class Emo {
    private static AssetManager am;
    private static boolean on = true;
    private static HashSet<String> have;
    private static final HashMap<String, SoftReference<Bitmap>> cache = new HashMap<>();
    private static final Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private static final Rect tb = new Rect();
    private static final RectF dst = new RectF();
    private static final StringBuilder key = new StringBuilder();

    private Emo() { }

    static void init(Context c, boolean art) {
        am = c.getAssets();
        on = art;
        if (have == null) {
            have = new HashSet<>();
            try {
                String[] list = am.list("emo");
                if (list != null) for (String s : list) if (s.endsWith(".webp")) have.add(s.substring(0, s.length() - 5));
            } catch (IOException ignored) { }
        }
    }

    /** 和 c.drawText(s, x, y, p) 一样，只是 emoji 换成手绘图。 */
    static void text(Canvas c, String s, float x, float y, Paint p) {
        if (s == null || !on || have == null || have.isEmpty() || !maybe(s)) { c.drawText(s, x, y, p); return; }
        int n = s.length();
        // 先看有没有能换的 emoji，没有就整段照常画（不拆开，保证和原来一模一样）
        int first = -1;
        for (int i = 0; i < n; ) {
            int e = cluster(s, i);
            if (e > i && have.contains(key.toString())) { first = i; break; }
            i += e > i ? e - i : Character.charCount(s.codePointAt(i));
        }
        if (first < 0) { c.drawText(s, x, y, p); return; }
        Paint.Align align = p.getTextAlign();
        float cur = x;
        if (align != Paint.Align.LEFT) {
            float w = p.measureText(s);
            cur = align == Paint.Align.CENTER ? x - w / 2 : x - w;
            p.setTextAlign(Paint.Align.LEFT);
        }
        boolean stroke = p.getStyle() == Paint.Style.STROKE;
        int runStart = 0;
        for (int i = 0; i < n; ) {
            int e = cluster(s, i);
            if (e > i && have.contains(key.toString())) {
                if (i > runStart) {
                    String run = s.substring(runStart, i);
                    c.drawText(run, cur, y, p);
                    cur += p.measureText(run);
                }
                String em = s.substring(i, e);
                float w = p.measureText(em);
                if (!stroke) pic(c, key.toString(), em, cur, y, w, p);
                cur += w;
                i = e;
                runStart = e;
            } else {
                i += e > i ? e - i : Character.charCount(s.codePointAt(i));
            }
        }
        if (runStart < n) c.drawText(s.substring(runStart), cur, y, p);
        p.setTextAlign(align);
    }

    static void text(Canvas c, String s, int start, int end, float x, float y, Paint p) {
        text(c, s.substring(start, end), x, y, p);
    }

    static void text(Canvas c, CharSequence s, int start, int end, float x, float y, Paint p) {
        text(c, s.subSequence(start, end).toString(), x, y, p);
    }

    static void text(Canvas c, char[] s, int index, int count, float x, float y, Paint p) {
        text(c, new String(s, index, count), x, y, p);
    }

    /** 画在系统 emoji 字形原本占的框里（同样的宽、同样的上下位置）。 */
    private static void pic(Canvas c, String k, String em, float x, float y, float w, Paint p) {
        Bitmap bm = get(k);
        if (bm == null) { c.drawText(em, x, y, p); return; }
        p.getTextBounds(em, 0, em.length(), tb);
        float bw = Math.max(w, tb.width()), bh = tb.height() > 0 ? tb.height() : p.getTextSize();
        float cx = x + w / 2, cy = y + (tb.height() > 0 ? tb.exactCenterY() : -p.getTextSize() * 0.35f);
        float box = Math.max(bw, bh) * 0.98f;
        float k2 = box / Math.max(bm.getWidth(), bm.getHeight());
        float dw = bm.getWidth() * k2, dh = bm.getHeight() * k2;
        dst.set(cx - dw / 2, cy - dh / 2, cx + dw / 2, cy + dh / 2);
        bp.setAlpha(p.getAlpha());
        bp.setColorFilter(p.getColorFilter());
        c.drawBitmap(bm, null, dst, bp);
    }

    private static Bitmap get(String k) {
        SoftReference<Bitmap> r = cache.get(k);
        Bitmap bm = r != null ? r.get() : null;
        if (bm != null) return bm;
        InputStream in = null;
        try {
            in = am.open("emo/" + k + ".webp");
            bm = BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            bm = null;
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) { }
        }
        if (bm != null) cache.put(k, new SoftReference<>(bm));
        return bm;
    }

    /** 粗筛：有代理对或者 U+2190 之后的符号才可能有 emoji（汉字区 U+3000 之后的普通字不算）。 */
    private static boolean maybe(String s) {
        for (int i = 0, n = s.length(); i < n; i++) {
            char ch = s.charAt(i);
            if (Character.isHighSurrogate(ch) || (ch >= 0x2190 && ch < 0x2C00) || ch == 0x3297 || ch == 0x3299) return true;
        }
        return false;
    }

    private static boolean start(int cp) {
        return cp >= 0x1F000 && cp <= 0x1FAFF && !(cp >= 0x1F3FB && cp <= 0x1F3FF) || cp >= 0x2190 && cp < 0x2C00;
    }

    /** 从 i 开始的一个 emoji（带变体符、肤色、零宽连接）的结尾；不是 emoji 时返回 i。key 里放文件名（码位十六进制，_ 连接，不含 FE0F）。 */
    private static int cluster(String s, int i) {
        int cp = s.codePointAt(i);
        if (!start(cp)) return i;
        key.setLength(0);
        key.append(Integer.toHexString(cp));
        int j = i + Character.charCount(cp), n = s.length();
        while (j < n) {
            int q = s.codePointAt(j);
            if (q == 0xFE0F) { j++; continue; }
            if (q == 0x20E3 || q >= 0x1F3FB && q <= 0x1F3FF) { key.append('_').append(Integer.toHexString(q)); j += Character.charCount(q); continue; }
            if (q == 0x200D && j + 1 < n) {
                int r = s.codePointAt(j + 1);
                key.append("_200d_").append(Integer.toHexString(r));
                j += 1 + Character.charCount(r);
                continue;
            }
            break;
        }
        return j;
    }
}
