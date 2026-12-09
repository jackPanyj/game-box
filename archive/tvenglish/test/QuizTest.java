package com.jack.tvenglish;

import java.io.FileInputStream;
import java.io.InputStream;
import java.util.*;

/** Plain-Java tests for Quiz (no JUnit). Arg 0: path to content.txt. */
public class QuizTest {
    static int checks = 0;

    static void ok(boolean cond, String msg) {
        checks++;
        if (!cond) throw new AssertionError(msg);
    }

    static String dump(List<Question> qs) {
        StringBuilder sb = new StringBuilder();
        for (Question q : qs) {
            sb.append(q.target.id).append('|');
            if (q.options != null) for (Item i : q.options) sb.append(i.id).append(',');
            sb.append('|').append(q.dialog == null ? "-" : q.dialog.id);
            sb.append('|').append(q.letters == null ? "-" : new String(q.letters)).append('|').append(q.prefilled).append('\n');
        }
        return sb.toString();
    }

    public static void main(String[] a) throws Exception {
        InputStream in = new FileInputStream(a[0]);
        Lessons L;
        try { L = Lessons.parse(in); } finally { in.close(); }

        ok(Quiz.stars(8, 8) == 3 && Quiz.stars(7, 8) == 3, "stars 7/8");
        ok(Quiz.stars(5, 8) == 2 && Quiz.stars(6, 8) == 2, "stars 5/8");
        ok(Quiz.stars(4, 8) == 1 && Quiz.stars(0, 8) == 1, "stars 4/8");

        int[] modes = {Quiz.LISTEN, Quiz.PICK_WORD, Quiz.SPELL, Quiz.TALK};
        for (Unit u : L.units) {
            for (int mode : modes) {
                for (int b = 0; b < 2; b++) {
                    boolean baby = b == 1;
                    for (long seed = 1; seed <= 20; seed++) {
                        String tag = "unit " + u.no + " mode " + mode + " baby " + baby + " seed " + seed;
                        List<Question> qs = Quiz.round(u, mode, baby, new Random(seed));
                        ok(qs.size() == 8, tag + ": size " + qs.size());
                        for (int i = 0; i < qs.size(); i++) {
                            Question q = qs.get(i);
                            if (i > 0) {
                                Question p = qs.get(i - 1);
                                ok(p.target != q.target, tag + ": adjacent same target");
                                if (mode == Quiz.TALK) ok(p.dialog != q.dialog, tag + ": adjacent same dialog");
                            }
                            if (mode == Quiz.LISTEN || mode == Quiz.PICK_WORD) {
                                List<Item> pics = u.pics();
                                ok(pics.contains(q.target), tag + ": target not pic");
                                ok(q.options.length == Math.min(baby ? 2 : 4, pics.size()), tag + ": option count " + q.options.length);
                                ok(new HashSet<Item>(Arrays.asList(q.options)).size() == q.options.length, tag + ": dup options");
                                ok(Arrays.asList(q.options).contains(q.target), tag + ": options lack target");
                                for (Item o : q.options) ok(pics.contains(o), tag + ": option not pic");
                            } else if (mode == Quiz.TALK) {
                                ok(q.dialog != null && u.dialogs.contains(q.dialog), tag + ": dialog");
                                ok(q.target == L.item(q.dialog.answer), tag + ": target is answer");
                                ok(Arrays.asList(q.options).contains(q.target), tag + ": options lack answer");
                                ok(new HashSet<Item>(Arrays.asList(q.options)).size() == q.options.length, tag + ": dup options");
                                ok(q.options.length == (baby ? 2 : 1 + q.dialog.wrong.length), tag + ": talk option count " + q.options.length);
                                Set<Item> allowed = new HashSet<Item>();
                                allowed.add(q.target);
                                for (String w : q.dialog.wrong) allowed.add(L.item(w));
                                for (Item o : q.options) ok(allowed.contains(o), tag + ": talk option unknown");
                            } else {
                                ok(u.spells().contains(q.target), tag + ": target not spell");
                                String w = q.target.en.toLowerCase();
                                ok(q.letters.length == w.length() + 2, tag + ": letters length");
                                char[] want = new char[w.length() + 2];
                                int k = 0;
                                char[] wc = w.toCharArray();
                                for (char c : wc) want[k++] = c;
                                Set<Character> extra = new HashSet<Character>();
                                char[] got = q.letters.clone();
                                Arrays.sort(got);
                                char[] rest = got.clone();
                                // remove the word's letters, the remainder must be two distinct non-word a-z letters
                                List<Character> rem = new ArrayList<Character>();
                                for (char c : rest) rem.add(c);
                                for (char c : wc) ok(rem.remove((Character) c), tag + ": missing letter " + c);
                                ok(rem.size() == 2, tag + ": extras " + rem.size());
                                for (char c : rem) {
                                    ok(c >= 'a' && c <= 'z' && w.indexOf(c) < 0, tag + ": bad distractor " + c);
                                    extra.add(c);
                                }
                                ok(extra.size() == 2, tag + ": distractors not distinct");
                                ok(q.prefilled == (baby ? 1 : 0), tag + ": prefilled " + q.prefilled);
                            }
                            if (mode != Quiz.SPELL) ok(q.prefilled == 0, tag + ": prefilled non-spell");
                        }
                        ok(dump(qs).equals(dump(Quiz.round(u, mode, baby, new Random(seed)))), tag + ": not deterministic");
                    }
                }
            }
            // EAR: pics then phrases, file order, no shuffle
            List<Question> ear = Quiz.round(u, Quiz.EAR, false, new Random(1));
            List<Item> exp = new ArrayList<Item>(u.pics());
            for (Item i : u.items) if (i.phrase && !i.pic) exp.add(i);
            ok(ear.size() == exp.size(), "unit " + u.no + " ear size");
            for (int i = 0; i < exp.size(); i++) ok(ear.get(i).target == exp.get(i), "unit " + u.no + " ear order " + i);
            // EAR 一轮里同一个词不能出现两次（独立于上面按实现写出的期望列表）：每个单元、几个种子、普通 / 宝宝模式
            for (int seed = 0; seed < 5; seed++) {
                for (boolean baby : new boolean[]{false, true}) {
                    List<Question> er = Quiz.round(u, Quiz.EAR, baby, new Random(seed));
                    java.util.Set<String> seen = new java.util.HashSet<String>();
                    for (Question q : er) ok(seen.add(q.target.id), "unit " + u.no + " seed " + seed + " baby " + baby + " ear repeats " + q.target.id);
                    ok(!er.isEmpty(), "unit " + u.no + " ear empty");
                }
            }
        }
        // Different seeds should (very likely) differ somewhere.
        Unit u3 = L.units.get(2);
        ok(!dump(Quiz.round(u3, Quiz.LISTEN, false, new Random(1))).equals(dump(Quiz.round(u3, Quiz.LISTEN, false, new Random(2)))), "seeds differ");
        // 反义词（long/short、big/small）的图是同一对，不能同时出现在一题的选项里
        ok("short".equals(Quiz.antonym("long")) && "long".equals(Quiz.antonym("short"))
                && "small".equals(Quiz.antonym("big")) && "big".equals(Quiz.antonym("small")) && Quiz.antonym("tall") == null, "antonym map");
        Unit u4 = null;
        for (Unit u : L.units) if (u.no == 4) u4 = u;
        ok(u4 != null, "unit 4 exists");
        int antoTargets = 0;
        for (int mode : new int[] {Quiz.LISTEN, Quiz.PICK_WORD}) {
            for (int b = 0; b < 2; b++) {
                for (long seed = 1; seed <= 200; seed++) {
                    for (Question q : Quiz.round(u4, mode, b == 1, new Random(seed))) {
                        String partner = Quiz.antonym(q.target.id);
                        if (partner == null) continue;
                        antoTargets++;
                        for (Item o : q.options) ok(!o.id.equals(partner), "unit 4 mode " + mode + " baby " + (b == 1) + " seed " + seed + ": " + q.target.id + " offered with " + partner);
                    }
                }
            }
        }
        ok(antoTargets > 100, "antonym targets exercised: " + antoTargets);
        System.out.println("QuizTest OK (" + checks + " checks)");
    }
}
