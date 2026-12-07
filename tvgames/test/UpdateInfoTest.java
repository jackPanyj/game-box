package com.jack.tvgames;

public class UpdateInfoTest {
    static int fails;
    static void check(boolean ok, String what) {
        if (!ok) { fails++; System.out.println("FAIL " + what); }
    }

    static String release(String tag, String assets) {
        return "{\"url\":\"https://api.github.com/x\",\"id\":1,\"tag_name\":\"" + tag + "\",\"name\":\"Game box\","
                + "\"assets\":[" + assets + "],\"body\":\"notes with \\\"game-box.apk\\\" mentioned\"}";
    }
    static String asset(String name, long size) {
        return "{\"url\":\"https://api.github.com/a\",\"name\":\"" + name + "\",\"content_type\":\"application/octet-stream\","
                + "\"size\": " + size + ",\"browser_download_url\":\"https://github.com/jackPanyj/game-box/releases/download/t/" + name + "\"}";
    }

    public static void main(String[] a) {
        // normal
        UpdateInfo u = UpdateInfo.parse(release("build-20261207-42", asset("notes.txt", 5) + "," + asset("game-box.apk", 8123456)));
        check(u.build == 42, "normal build");
        check(u.apkUrl != null && u.apkUrl.endsWith("/game-box.apk"), "normal url " + u.apkUrl);
        check(u.size == 8123456, "normal size " + u.size);
        check(u.isNewerThan(41), "normal newer than 41");
        check(!u.isNewerThan(42), "normal not newer than 42");
        // noApkAsset
        u = UpdateInfo.parse(release("build-20261207-42", asset("other.zip", 9)));
        check(u.apkUrl == null, "noApkAsset url");
        check(!u.isNewerThan(0), "noApkAsset newer");
        // badTag
        u = UpdateInfo.parse(release("v1.0", asset("game-box.apk", 100)));
        check(u.build == -1, "badTag build " + u.build);
        check(!u.isNewerThan(0), "badTag newer");
        // localBuild
        u = UpdateInfo.parse(release("build-20261207-1", asset("game-box.apk", 100)));
        check(u.isNewerThan(0), "localBuild newer");
        // garbage
        u = UpdateInfo.parse("not json");
        check(u.build == -1 && u.apkUrl == null && !u.isNewerThan(0), "garbage");
        check(UpdateInfo.buildOf("build-20261207-7") == 7 && UpdateInfo.buildOf(null) == -1, "buildOf");

        if (fails > 0) { System.out.println(fails + " failed"); System.exit(1); }
        System.out.println("UpdateInfoTest: all passed");
    }
}
