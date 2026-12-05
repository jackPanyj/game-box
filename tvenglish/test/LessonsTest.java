package com.jack.tvenglish;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.InputStream;

/** Plain-Java tests for Lessons (no JUnit). Arg 0: path to content.txt. */
public class LessonsTest {
    static int checks = 0;

    static void ok(boolean cond, String msg) {
        checks++;
        if (!cond) throw new AssertionError(msg);
    }

    static Lessons load(String path) throws Exception {
        InputStream in = new FileInputStream(path);
        try { return Lessons.parse(in); } finally { in.close(); }
    }

    static Lessons parseStr(String s) throws Exception {
        return Lessons.parse(new ByteArrayInputStream(s.getBytes("UTF-8")));
    }

    static void expectFail(String name, String text, String... mustContain) throws Exception {
        try {
            parseStr(text);
        } catch (IllegalArgumentException e) {
            ok(e.getMessage().contains("content.txt:"), name + ": message lacks content.txt: -> " + e.getMessage());
            for (String m : mustContain) ok(e.getMessage().contains(m), name + ": message lacks '" + m + "' -> " + e.getMessage());
            return;
        }
        ok(false, name + ": expected IllegalArgumentException");
    }

    public static void main(String[] args) throws Exception {
        Lessons L = load(args[0]);
        ok(L.units.size() == 6, "6 units");
        for (Unit u : L.units) {
            ok(u.pics().size() >= 4, "unit " + u.no + " pics>=4: " + u.pics().size());
            ok(u.dialogs.size() >= 4 && u.dialogs.size() <= 6, "unit " + u.no + " dialogs 4..6: " + u.dialogs.size());
            ok(u.spells().size() >= 3, "unit " + u.no + " has spells");
            for (Item it : u.spells()) {
                ok(it.pic, it.id + " spell must be pic");
                ok(it.en.length() >= 3 && it.en.length() <= 7, it.id + " spell length 3..7");
                ok(it.en.indexOf(' ') < 0, it.id + " spell has no space");
            }
            for (Dialog d : u.dialogs) {
                ok(L.item(d.answer) != null, d.id + " answer exists");
                ok(d.wrong.length >= 1 && d.wrong.length <= 2, d.id + " wrong count");
                for (String w : d.wrong) {
                    ok(L.item(w) != null, d.id + " wrong exists: " + w);
                    ok(!w.equals(d.answer), d.id + " wrong != answer");
                }
                ok(d.action != null && d.prop != null, d.id + " scene parsed");
                ok(d.prop.equals("-") || (L.item(d.prop) != null && L.item(d.prop).pic), d.id + " prop is pic or -");
                ok(d.zh.length() > 0, d.id + " zh");
            }
        }
        ok(L.item("mr").sayEn.equals("Mister."), "mr say");
        ok(L.item("miss").sayEn.equals("Miss."), "miss say");
        ok(L.item("mum").sayEn.equals("Mum."), "mum say");
        ok(L.item("cola").sayEn.equals("Cola."), "cola say");
        ok(L.item("ice_cream").spell == false, "ice_cream not spell");
        ok(L.item("ice_cream").pic, "ice_cream pic");
        ok(L.item("pencil").sayEn.equals("pencil") || L.item("pencil").sayEn.equals("Pencil."), "pencil say defaults");
        ok(L.item("nope_not_there") == null, "unknown id -> null");

        // defaults for say fields
        Lessons t = parseStr("U\t1\tA\t甲\t*\nW\tfoo\tFoo\t富\tpic,spell\nW\tbar\tBar\t吧\t-\tsay=Bar!\tsayzh=巴\n");
        ok(t.item("foo").sayEn.equals("Foo") && t.item("foo").sayZh.equals("富"), "say defaults");
        ok(t.item("bar").sayEn.equals("Bar!") && t.item("bar").sayZh.equals("巴"), "say overrides");
        ok(t.item("bar").pic == false && t.item("foo").spell, "flags");
        ok(t.units.get(0).icon.equals("*") && t.units.get(0).no == 1, "unit fields");

        // errors
        expectFail("bad dialog ref",
            "U\t1\tA\t甲\t*\nW\ta1\tA\t啊\tpic\nW\tb1\tB\t比\tpic\nD\td1_1\t情境\ta1\tzzz\twave:-\n", "zzz");
        expectFail("W before U", "W\ta1\tA\t啊\tpic\n", ":1");
        expectFail("bad id", "U\t1\tA\t甲\t*\nW\tBad Id\tA\t啊\tpic\n", ":2");
        expectFail("dup id", "U\t1\tA\t甲\t*\nW\ta1\tA\t啊\tpic\nW\ta1\tB\t比\tpic\n", ":3");
        expectFail("bad flag", "U\t1\tA\t甲\t*\nW\ta1\tA\t啊\tbogus\n", ":2");
        expectFail("bad action",
            "U\t1\tA\t甲\t*\nW\ta1\tA\t啊\tpic\nW\tb1\tB\t比\tpic\nD\td1_1\t情境\ta1\tb1\tdance:-\n", ":4");
        expectFail("bad prop",
            "U\t1\tA\t甲\t*\nW\ta1\tA\t啊\tpic\nW\tb1\tB\t比\t-\nD\td1_1\t情境\ta1\tb1\twave:b1\n", ":4");
        expectFail("cross-unit wrong",
            "U\t1\tA\t甲\t*\nW\ta1\tA\t啊\tpic\nU\t2\tB\t乙\t*\nW\tb1\tB\t比\tpic\nD\td2_1\t情境\tb1\ta1\twave:-\n", ":5");
        expectFail("cross-unit prop",
            "U\t1\tA\t甲\t*\nW\ta1\tA\t啊\tpic\nU\t2\tB\t乙\t*\nW\tb1\tB\t比\tpic\nW\tb2\tC\t西\tpic\nD\td2_1\t情境\tb1\tb2\tpoint:a1\n", ":6", "prop");
        expectFail("unknown record", "X\t1\n", ":1");

        System.out.println("LessonsTest OK (" + checks + " checks)");
    }
}
