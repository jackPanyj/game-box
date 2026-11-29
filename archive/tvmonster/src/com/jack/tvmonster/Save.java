package com.jack.tvmonster;

import java.util.ArrayList;

/**
 * 冒险进度（纯 Java）：在哪、几枚徽章、果果、队伍、朋友之家、图鉴。
 * 存成一行紧凑的字符串放进 SharedPreferences：
 *   m1|地图|x|y|朝向|徽章|果果|冠军|见过(16进制)|朋友(16进制)|队伍|朋友之家
 *   每只小怪物写成 种类.等级.经验.血量，队伍/朋友之家里用逗号隔开。
 */
final class Save {
    static final int TEAM = 4, BOX_MAX = 40, BERRY_MAX = 10;

    int map = World.START_MAP, x = World.START_X, y = World.START_Y, dir = World.START_DIR;
    int badges, berries = 5, champ, seen, own;
    final Mon[] team = new Mon[TEAM];
    final ArrayList<Mon> box = new ArrayList<>();

    int teamSize() { int n = 0; for (Mon m : team) if (m != null) n++; return n; }

    void see(int sp) { seen |= 1 << sp; }
    void befriend(int sp) { seen |= 1 << sp; own |= 1 << sp; }
    boolean seen(int sp) { return (seen >> sp & 1) != 0; }
    boolean owned(int sp) { return (own >> sp & 1) != 0; }
    int ownCount() { return Integer.bitCount(own); }

    /** 新朋友：队伍没满进队伍，满了去朋友之家。返回 0 进队伍、1 去朋友之家、-1 都满了（只记进图鉴）。 */
    int add(Mon m) {
        befriend(m.sp);
        for (int i = 0; i < TEAM; i++) if (team[i] == null) { team[i] = m; return 0; }
        if (box.size() < BOX_MAX) { box.add(m); return 1; }
        return -1;
    }

    void healAll() {
        for (Mon m : team) if (m != null) m.healAll();
        for (Mon m : box) m.healAll();
    }

    String encode() {
        StringBuilder b = new StringBuilder("m1");
        b.append('|').append(map).append('|').append(x).append('|').append(y).append('|').append(dir)
                .append('|').append(badges).append('|').append(berries).append('|').append(champ)
                .append('|').append(Integer.toHexString(seen)).append('|').append(Integer.toHexString(own)).append('|');
        boolean first = true;
        for (Mon m : team) if (m != null) { if (!first) b.append(','); b.append(m.encode()); first = false; }
        b.append('|');
        for (int i = 0; i < box.size(); i++) { if (i > 0) b.append(','); b.append(box.get(i).encode()); }
        return b.toString();
    }

    /** 读不出来（没有存档、格式坏了）就返回 null。 */
    static Save decode(String s) {
        if (s == null || !s.startsWith("m1|")) return null;
        try {
            String[] p = s.split("\\|", -1);
            if (p.length != 12) return null;
            Save g = new Save();
            g.map = Integer.parseInt(p[1]);
            g.x = Integer.parseInt(p[2]);
            g.y = Integer.parseInt(p[3]);
            g.dir = Integer.parseInt(p[4]) & 3;
            g.badges = Math.max(0, Math.min(3, Integer.parseInt(p[5])));
            g.berries = Math.max(0, Math.min(99, Integer.parseInt(p[6])));
            g.champ = Integer.parseInt(p[7]);
            g.seen = (int) Long.parseLong(p[8], 16);
            g.own = (int) Long.parseLong(p[9], 16);
            if (g.map < 0 || g.map >= World.MAPS.length || !World.walkable(g.map, g.x, g.y, g.badges)
                    || World.warpAt(g.map, g.x, g.y) != null) {
                g.map = World.TREE_MAP; g.x = World.TREE_X; g.y = World.TREE_Y + 1; g.dir = 0;
            }
            int i = 0;
            if (!p[10].isEmpty()) for (String t : p[10].split(",")) if (i < TEAM) g.team[i++] = Mon.decode(t);
            if (!p[11].isEmpty()) for (String t : p[11].split(",")) if (g.box.size() < BOX_MAX) g.box.add(Mon.decode(t));
            if (g.teamSize() == 0) return null;
            return g;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
