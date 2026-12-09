package com.jack.tvenglish;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Question generation, star rating and spelling letter pool. Pure Java (no Android). */
final class Quiz {
    static final int LISTEN = 0, PICK_WORD = 1, SPELL = 2, TALK = 3, EAR = 4;
    static final int ROUND = 8;

    private Quiz() {}

    /** Eight questions for the mode (EAR: every pic word then every phrase that is not also a pic word, in file order). */
    static List<Question> round(Unit u, int mode, boolean baby, Random r) {
        List<Question> out = new ArrayList<Question>();
        if (mode == EAR) {
            for (Item i : u.pics()) out.add(plain(i));
            for (Item i : u.items) if (i.phrase && !i.pic) out.add(plain(i));   // 既是图词又是短句的（Good morning!）只放一次
            return out;
        }
        if (mode == TALK) {
            for (Dialog d : pickSeq(u.dialogs, r)) out.add(talk(u, d, baby, r));
            return out;
        }
        List<Item> pool = mode == SPELL ? u.spells() : u.pics();
        for (Item t : pickSeq(pool, r)) {
            if (mode == SPELL) out.add(spell(t, baby, r));
            else out.add(choice(u, t, baby, r));
        }
        return out;
    }

    static int stars(int firstTryRight, int total) {
        if (total <= 0) return 1;
        double p = (double) firstTryRight / total;
        return p >= 0.85 ? 3 : p >= 0.6 ? 2 : 1;
    }

    /** ROUND picks from the pool: shuffled cycles, no two neighbours equal unless the pool has one entry. */
    private static <T> List<T> pickSeq(List<T> pool, Random r) {
        List<T> seq = new ArrayList<T>();
        if (pool.isEmpty()) return seq;
        T last = null;
        while (seq.size() < ROUND) {
            List<T> cycle = new ArrayList<T>(pool);
            Collections.shuffle(cycle, r);
            if (cycle.size() > 1 && cycle.get(0) == last) Collections.swap(cycle, 0, 1 + r.nextInt(cycle.size() - 1));
            for (T t : cycle) {
                if (seq.size() >= ROUND) break;
                seq.add(t);
                last = t;
            }
        }
        return seq;
    }

    private static Question plain(Item t) {
        Question q = new Question();
        q.target = t;
        q.options = new Item[0];
        return q;
    }

    private static Question choice(Unit u, Item t, boolean baby, Random r) {
        List<Item> others = new ArrayList<Item>(u.pics());
        others.remove(t);
        Collections.shuffle(others, r);
        // 反义词的图是同一对（只差高光框），别拿来当干扰项：挪到最后，选项不够时才用
        String partner = antonym(t.id);
        if (partner != null) {
            for (int i = 0; i < others.size(); i++) {
                if (others.get(i).id.equals(partner)) { others.add(others.remove(i)); break; }
            }
        }
        int n = Math.min(baby ? 2 : 4, others.size() + 1);
        List<Item> opts = new ArrayList<Item>(others.subList(0, n - 1));
        opts.add(t);
        Collections.shuffle(opts, r);
        Question q = new Question();
        q.target = t;
        q.options = opts.toArray(new Item[0]);
        return q;
    }

    /** Picture pairs that share one drawing (only the highlight frame differs). */
    private static final String[][] ANTONYMS = {{"long", "short"}, {"big", "small"}};

    /** The partner whose picture is the same pair as this id, or null. */
    static String antonym(String id) {
        for (String[] p : ANTONYMS) {
            if (p[0].equals(id)) return p[1];
            if (p[1].equals(id)) return p[0];
        }
        return null;
    }

    private static Question talk(Unit u, Dialog d, boolean baby, Random r) {
        Item ans = lookup(u, d.answer);
        List<Item> wrong = new ArrayList<Item>();
        for (String w : d.wrong) wrong.add(lookup(u, w));
        Collections.shuffle(wrong, r);
        List<Item> opts = new ArrayList<Item>();
        opts.add(ans);
        if (baby) opts.add(wrong.get(0)); else opts.addAll(wrong);
        Collections.shuffle(opts, r);
        Question q = new Question();
        q.target = ans;
        q.dialog = d;
        q.options = opts.toArray(new Item[0]);
        return q;
    }

    private static Item lookup(Unit u, String id) {
        for (Item i : u.items) if (i.id.equals(id)) return i;
        throw new IllegalStateException("item not in unit " + u.no + ": " + id);
    }

    private static Question spell(Item t, boolean baby, Random r) {
        String w = t.en.toLowerCase();
        List<Character> ls = new ArrayList<Character>();
        for (char c : w.toCharArray()) ls.add(c);
        Collections.shuffle(ls, r);
        List<Character> abc = new ArrayList<Character>();
        for (char c = 'a'; c <= 'z'; c++) if (w.indexOf(c) < 0) abc.add(c);
        Collections.shuffle(abc, r);
        ls.add(abc.get(0));
        ls.add(abc.get(1));
        Collections.shuffle(ls, r);
        char[] letters = new char[ls.size()];
        for (int i = 0; i < letters.length; i++) letters[i] = ls.get(i);
        Question q = new Question();
        q.target = t;
        q.letters = letters;
        q.prefilled = baby ? 1 : 0;
        q.options = new Item[0];
        return q;
    }
}

final class Question {
    Item target;
    Item[] options;
    Dialog dialog;
    char[] letters;
    /** Letters already placed (1 in baby SPELL mode = the first letter), else 0. */
    int prefilled;
}
