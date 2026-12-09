package com.jack.tvenglish;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Textbook content parsed from assets/tvenglish/content.txt. Pure Java (no Android) so it can be
 * unit-tested on the desktop; see tvenglish/test/run.sh.
 *
 * Format (UTF-8, tab separated, lines starting with # are comments):
 *   U  no  en  zh  icon
 *   W  id  en  zh  flags  [say=..]  [sayzh=..]      flags: pic,spell,phrase,func or -
 *   D  id  zh-context  answerId  wrongId  [wrongId]  action:prop
 */
final class Lessons {
    private static final Set<String> FLAGS = new HashSet<String>(Arrays.asList("pic", "spell", "phrase", "func"));
    private static final Set<String> ACTIONS = new HashSet<String>(Arrays.asList(
            "wave", "give", "thank", "greet_morning", "greet_night", "birthday", "intro", "point", "eat", "drink", "like"));

    final List<Unit> units = new ArrayList<Unit>();
    private final Map<String, Item> byId = new HashMap<String, Item>();

    Item item(String id) { return byId.get(id); }

    private static IllegalArgumentException err(int line, String why) {
        return new IllegalArgumentException("content.txt:" + line + ": " + why);
    }

    static Lessons parse(InputStream in) throws IOException {
        Lessons L = new Lessons();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        Map<String, Integer> idLine = new HashMap<String, Integer>();
        Map<Dialog, Integer> dialogLine = new HashMap<Dialog, Integer>();
        Map<Dialog, Unit> dialogUnit = new HashMap<Dialog, Unit>();
        Set<Integer> unitNos = new HashSet<Integer>();
        Unit cur = null;
        String s;
        int n = 0;
        while ((s = r.readLine()) != null) {
            n++;
            if (n == 1 && s.length() > 0 && s.charAt(0) == '﻿') s = s.substring(1);
            if (s.trim().isEmpty() || s.startsWith("#")) continue;
            String[] c = s.split("\t", -1);
            String kind = c[0];
            if (kind.equals("U")) {
                if (c.length != 5) throw err(n, "U line needs 5 columns, got " + c.length);
                Unit u = new Unit();
                try { u.no = Integer.parseInt(c[1]); } catch (NumberFormatException e) { throw err(n, "bad unit number '" + c[1] + "'"); }
                if (!unitNos.add(u.no)) throw err(n, "duplicate unit " + u.no);
                u.en = c[2]; u.zh = c[3]; u.icon = c[4];
                if (u.en.isEmpty() || u.zh.isEmpty() || u.icon.isEmpty()) throw err(n, "empty field in U line");
                L.units.add(u);
                cur = u;
            } else if (kind.equals("W")) {
                if (cur == null) throw err(n, "W line before any U line");
                if (c.length < 5) throw err(n, "W line needs at least 5 columns, got " + c.length);
                Item it = new Item();
                it.id = c[1]; it.en = c[2]; it.zh = c[3];
                checkId(n, it.id, idLine);
                if (it.en.isEmpty() || it.zh.isEmpty()) throw err(n, "empty en/zh for " + it.id);
                if (!c[4].equals("-") && !c[4].isEmpty()) {
                    for (String f : c[4].split(",")) {
                        if (!FLAGS.contains(f)) throw err(n, "unknown flag '" + f + "'");
                        if (f.equals("pic")) it.pic = true;
                        else if (f.equals("spell")) it.spell = true;
                        else if (f.equals("phrase")) it.phrase = true;
                        else it.func = true;
                    }
                }
                if (it.spell && !it.pic) throw err(n, it.id + ": spell requires pic");
                it.sayEn = it.en; it.sayZh = it.zh;
                for (int i = 5; i < c.length; i++) {
                    if (c[i].startsWith("say=")) it.sayEn = c[i].substring(4);
                    else if (c[i].startsWith("sayzh=")) it.sayZh = c[i].substring(6);
                    else throw err(n, "unexpected column '" + c[i] + "'");
                }
                if (it.sayEn.isEmpty() || it.sayZh.isEmpty()) throw err(n, "empty say for " + it.id);
                cur.items.add(it);
                L.byId.put(it.id, it);
            } else if (kind.equals("D")) {
                if (cur == null) throw err(n, "D line before any U line");
                if (c.length < 6 || c.length > 7) throw err(n, "D line needs 6 or 7 columns, got " + c.length);
                Dialog d = new Dialog();
                d.id = c[1]; d.zh = c[2]; d.answer = c[3];
                checkId(n, d.id, idLine);
                if (d.zh.isEmpty()) throw err(n, "empty context for " + d.id);
                d.wrong = Arrays.copyOfRange(c, 4, c.length - 1);
                String scene = c[c.length - 1];
                int k = scene.indexOf(':');
                if (k < 0) throw err(n, "scene must be action:prop, got '" + scene + "'");
                d.action = scene.substring(0, k);
                d.prop = scene.substring(k + 1);
                if (!ACTIONS.contains(d.action)) throw err(n, "unknown action '" + d.action + "'");
                if (d.prop.isEmpty()) throw err(n, "empty prop (use -)");
                cur.dialogs.add(d);
                dialogLine.put(d, n);
                dialogUnit.put(d, cur);
            } else {
                throw err(n, "unknown line type '" + kind + "'");
            }
        }
        // Cross references are checked at the end: dialogs may only use items of their own unit.
        for (Unit u : L.units) {
            for (Dialog d : u.dialogs) {
                int ln = dialogLine.get(d);
                Set<String> seen = new HashSet<String>();
                seen.add(d.answer);
                checkRef(L, u, d, d.answer, ln);
                for (String w : d.wrong) {
                    if (!seen.add(w)) throw err(ln, d.id + ": repeated option '" + w + "'");
                    checkRef(L, u, d, w, ln);
                }
                if (!d.prop.equals("-")) {
                    Item p = L.item(d.prop);
                    if (p == null) throw err(ln, d.id + ": unknown prop '" + d.prop + "'");
                    if (!p.pic) throw err(ln, d.id + ": prop '" + d.prop + "' is not a pic item");
                    if (!u.items.contains(p)) throw err(ln, d.id + ": prop '" + d.prop + "' is not in unit " + u.no);
                }
            }
        }
        return L;
    }

    private static void checkId(int n, String id, Map<String, Integer> seen) {
        if (!id.matches("[a-z0-9_]+")) throw err(n, "bad id '" + id + "' (lowercase letters, digits, _)");
        if (seen.containsKey(id)) throw err(n, "duplicate id '" + id + "' (first at line " + seen.get(id) + ")");
        seen.put(id, n);
    }

    private static void checkRef(Lessons L, Unit u, Dialog d, String id, int line) {
        Item it = L.item(id);
        if (it == null) throw err(line, d.id + ": unknown item id '" + id + "'");
        if (!u.items.contains(it)) throw err(line, d.id + ": '" + id + "' is not in unit " + u.no);
    }
}

final class Unit {
    int no;
    String en, zh, icon;
    final List<Item> items = new ArrayList<Item>();
    final List<Dialog> dialogs = new ArrayList<Dialog>();

    List<Item> pics() {
        List<Item> r = new ArrayList<Item>();
        for (Item i : items) if (i.pic) r.add(i);
        return r;
    }

    List<Item> spells() {
        List<Item> r = new ArrayList<Item>();
        for (Item i : items) if (i.spell) r.add(i);
        return r;
    }
}

final class Item {
    String id, en, zh;
    boolean pic, spell, phrase, func;
    String sayEn, sayZh;
}

final class Dialog {
    String id, zh, answer;
    String[] wrong;
    String action, prop;
}
