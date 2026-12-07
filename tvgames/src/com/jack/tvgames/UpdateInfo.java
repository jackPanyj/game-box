package com.jack.tvgames;

/**
 * GitHub「最新 Release」接口返回的 JSON 里，取出盒子更新要用的三样：构建序号、game-box.apk 的下载地址和大小。
 * 纯 Java，不依赖 Android（org.json 在桌面上跑不了），所以能在电脑上直接测，见 tvgames/test。
 * 只做字符串查找：GitHub 的 asset 对象里 name 在前，size、browser_download_url 在后，中间的 uploader 对象没有这两个键。
 */
final class UpdateInfo {
    static final String APK = "game-box.apk";

    final int build;       // tag「build-日期-序号」最后的序号；取不到是 -1
    final String apkUrl;   // 没有 game-box.apk 附件时为 null
    final long size;

    private UpdateInfo(int build, String apkUrl, long size) {
        this.build = build; this.apkUrl = apkUrl; this.size = size;
    }

    boolean isNewerThan(int versionCode) {
        return build > versionCode && apkUrl != null && size > 0;
    }

    static UpdateInfo parse(String json) {
        if (json == null) return new UpdateInfo(-1, null, 0);
        int build = buildOf(stringAt(json, "\"tag_name\"", 0));
        String url = null;
        long size = 0;
        int assets = json.indexOf("\"assets\"");
        int at = assets < 0 ? -1 : findName(json, assets);
        if (at >= 0) {
            url = stringAt(json, "\"browser_download_url\"", at);
            size = longAt(json, "\"size\"", at);
        }
        return new UpdateInfo(build, url, size);
    }

    /** "build-20261207-42" → 42；格式不对返回 -1。 */
    static int buildOf(String tag) {
        if (tag == null || !tag.startsWith("build-")) return -1;
        String n = tag.substring(tag.lastIndexOf('-') + 1);
        try {
            return n.isEmpty() ? -1 : Integer.parseInt(n);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** 从 from 起找 "name" : "game-box.apk"，返回它后面的位置；找不到返回 -1。 */
    private static int findName(String s, int from) {
        int i = from;
        while ((i = s.indexOf("\"name\"", i)) >= 0) {
            String v = stringAt(s, "\"name\"", i);
            i += 6;
            if (APK.equals(v)) return i;
        }
        return -1;
    }

    /** 从 from 起找到 key，读它冒号后面的字符串值（不处理转义，这几个值里没有）。 */
    private static String stringAt(String s, String key, int from) {
        int v = valueStart(s, key, from);
        if (v < 0 || v >= s.length() || s.charAt(v) != '"') return null;
        int end = s.indexOf('"', v + 1);
        return end < 0 ? null : s.substring(v + 1, end);
    }

    private static long longAt(String s, String key, int from) {
        int v = valueStart(s, key, from);
        if (v < 0) return 0;
        int e = v;
        while (e < s.length() && Character.isDigit(s.charAt(e))) e++;
        try {
            return e == v ? 0 : Long.parseLong(s.substring(v, e));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private static int valueStart(String s, String key, int from) {
        int k = s.indexOf(key, from);
        if (k < 0) return -1;
        int i = k + key.length();
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        if (i >= s.length() || s.charAt(i) != ':') return -1;
        i++;
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        return i;
    }
}
