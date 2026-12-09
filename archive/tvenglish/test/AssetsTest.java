package com.jack.tvenglish;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Checks the generated audio on disk against content.txt. Arg 0: path to content.txt. */
public class AssetsTest {
    static int checks = 0;

    static void ok(boolean cond, String msg) {
        checks++;
        if (!cond) throw new AssertionError(msg);
    }

    static long dirSize(File d) {
        long n = 0;
        File[] fs = d.listFiles();
        if (fs == null) return 0;
        for (File f : fs) n += f.isDirectory() ? dirSize(f) : f.length();
        return n;
    }

    public static void main(String[] args) throws Exception {
        File content = new File(args[0]);
        File dir = content.getAbsoluteFile().getParentFile();
        Set<String> expect = new HashSet<String>();
        BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(content), "UTF-8"));
        for (String line; (line = r.readLine()) != null; ) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] c = line.split("\t");
            if (c[0].equals("W")) { expect.add("en/" + c[1] + ".ogg"); expect.add("zh/" + c[1] + ".ogg"); }
            else if (c[0].equals("D")) expect.add("zh/" + c[1] + ".ogg");
        }
        r.close();
        ok(expect.size() > 100, "content.txt yielded too few audio ids: " + expect.size());

        for (String p : expect) {
            File f = new File(dir, p);
            ok(f.isFile() && f.length() > 0, "missing audio file " + p);
        }

        File lenTxt = new File(dir, "len.txt");
        ok(lenTxt.isFile(), "missing len.txt");
        Map<String, Integer> lens = new HashMap<String, Integer>();
        r = new BufferedReader(new InputStreamReader(new FileInputStream(lenTxt), "UTF-8"));
        for (String line; (line = r.readLine()) != null; ) {
            if (line.isEmpty()) continue;
            String[] c = line.split("\t");
            lens.put(c[0], Integer.parseInt(c[1]));
        }
        r.close();
        for (String p : expect) {
            Integer ms = lens.get(p);
            ok(ms != null, "len.txt has no duration for " + p);
            ok(ms >= 200 && ms <= 6000, "duration out of 200..6000 ms for " + p + ": " + ms);
        }
        for (String p : lens.keySet()) ok(expect.contains(p), "len.txt has stale entry " + p);

        long size = dirSize(dir);
        ok(size <= 4718592L, "assets/tvenglish is " + size + " bytes, over 4718592");
        System.out.println("AssetsTest OK (" + checks + " checks, " + expect.size() + " clips, " + size + " bytes)");
    }
}
