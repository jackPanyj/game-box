package com.jack.tvsolitaire;

import java.util.Random;

/**
 * 纸牌接龙（Klondike，每次翻 1 张）的规则，纯 Java，不依赖 Android，方便单独测试。
 * 牌用 0..51 表示：花色 = c / 13（0 黑桃、1 红心、2 梅花、3 方块），点数 = c % 13 + 1（1 = A，13 = K）。
 * 牌堆编号：0 牌库，1 翻开的牌，2..5 四个收牌区（第 i 个只收花色 i），6..12 七列。
 * 每列底下 down[p] 张是扣着的，上面的是翻开的。
 */
final class Klondike {
    static final int STOCK = 0, WASTE = 1, FOUND = 2, TAB = 6, PILES = 13;

    final int[][] pile = new int[PILES][52];
    final int[] n = new int[PILES];
    final int[] down = new int[PILES];

    static int suit(int c) { return c / 13; }
    static int rank(int c) { return c % 13 + 1; }
    static boolean red(int c) { int s = c / 13; return s == 1 || s == 3; }
    static boolean isTab(int p) { return p >= TAB && p < TAB + 7; }
    static boolean isFound(int p) { return p >= FOUND && p < FOUND + 4; }

    int top(int p) { return n[p] == 0 ? -1 : pile[p][n[p] - 1]; }
    int faceUp(int p) { return isTab(p) ? n[p] - down[p] : (p == STOCK ? 0 : n[p]); }

    /** 发牌。easy = 宝宝模式：A 和 2 放在各列最上面和牌库最上面，一开局就有牌可走。 */
    void deal(Random rnd, boolean easy) {
        int[] deck = new int[52];
        for (int i = 0; i < 52; i++) deck[i] = i;
        for (int i = 51; i > 0; i--) { int j = rnd.nextInt(i + 1); int t = deck[i]; deck[i] = deck[j]; deck[j] = t; }
        if (easy) {   // 把 8 张 A / 2 换到数组末尾（deck[44..51]）
            int pos = 51;
            for (int i = 0; i <= pos; i++)
                if (rank(deck[i]) <= 2) { int t = deck[i]; deck[i] = deck[pos]; deck[pos] = t; pos--; i--; }
        }
        java.util.Arrays.fill(n, 0);
        java.util.Arrays.fill(down, 0);
        // deck[0..20] 扣着发到七列，deck[45..51] 是七列最上面翻开的，deck[21..44] 进牌库，deck[44] 在牌库顶
        int k = 0;
        for (int i = 0; i < 7; i++) {
            int p = TAB + i;
            for (int j = 0; j < i; j++) pile[p][n[p]++] = deck[k++];
            pile[p][n[p]++] = deck[45 + i];
            down[p] = i;
        }
        for (int i = 21; i <= 44; i++) pile[STOCK][n[STOCK]++] = deck[i];
    }

    /** 从牌库翻一张；牌库空了就把翻开的牌全部扣回去。返回是否有变化。 */
    boolean draw() {
        if (n[STOCK] > 0) {
            pile[WASTE][n[WASTE]++] = pile[STOCK][--n[STOCK]];
            return true;
        }
        if (n[WASTE] == 0) return false;
        while (n[WASTE] > 0) pile[STOCK][n[STOCK]++] = pile[WASTE][--n[WASTE]];
        return true;
    }

    boolean canDraw() { return n[STOCK] + n[WASTE] > 0; }

    /** 能不能把 from 顶上的 count 张拿起来（必须是翻开的，牌库不能拿）。 */
    boolean canPick(int from, int count) {
        if (count <= 0 || from == STOCK) return false;
        if (isTab(from)) return count <= n[from] - down[from];
        return count == 1 && n[from] > 0;
    }

    /** 牌 c 能不能接在列 p 上。 */
    boolean fitsTab(int c, int p) {
        int t = top(p);
        if (t < 0) return rank(c) == 13;
        if (n[p] - down[p] <= 0) return false;
        return red(t) != red(c) && rank(t) == rank(c) + 1;
    }

    boolean fitsFound(int c, int p) {
        if (suit(c) != p - FOUND) return false;
        return rank(c) == n[p] + 1;
    }

    boolean canMove(int from, int count, int to) {
        if (from == to || !canPick(from, count)) return false;
        int c = pile[from][n[from] - count];
        if (isFound(to)) return count == 1 && fitsFound(c, to);
        if (isTab(to)) return fitsTab(c, to);
        return false;
    }

    /** 搬牌；如果列顶露出了扣着的牌，自动翻开。返回是否翻开了一张。 */
    boolean move(int from, int count, int to) {
        int start = n[from] - count;
        for (int i = 0; i < count; i++) pile[to][n[to]++] = pile[from][start + i];
        n[from] = start;
        if (isTab(from) && n[from] > 0 && down[from] >= n[from]) { down[from] = n[from] - 1; return true; }
        if (isTab(from) && n[from] == 0) down[from] = 0;
        return false;
    }

    /** 这张牌（某堆顶上的）该进的收牌区。 */
    static int foundFor(int c) { return FOUND + suit(c); }

    boolean won() {
        for (int i = 0; i < 4; i++) if (n[FOUND + i] != 13) return false;
        return true;
    }

    /** 牌库、翻开的牌都没了，所有牌都翻开：剩下的可以自动收完。 */
    boolean allOpen() {
        if (n[STOCK] + n[WASTE] > 0) return false;
        for (int i = 0; i < 7; i++) if (down[TAB + i] > 0) return false;
        return true;
    }

    /** 能直接进收牌区的一张牌所在的堆（翻开的牌优先），没有返回 -1。 */
    int autoFoundationFrom() {
        if (n[WASTE] > 0 && fitsFound(top(WASTE), foundFor(top(WASTE)))) return WASTE;
        int best = -1, bestRank = 99;
        for (int i = 0; i < 7; i++) {
            int p = TAB + i, t = top(p);
            if (t >= 0 && fitsFound(t, foundFor(t)) && rank(t) < bestRank) { best = p; bestRank = rank(t); }
        }
        return best;
    }

    /**
     * 提示一步有用的走法：{from, count, to}；翻牌是 {STOCK, 0, WASTE}；没有返回 null。
     * 只提示真正有进展的走法（不会让两列来回倒腾）。
     */
    int[] hint(boolean allowDraw) {
        // 1. 进收牌区
        int f = autoFoundationFrom();
        if (f >= 0) return new int[]{f, 1, foundFor(top(f))};
        // 2. 整串挪走能翻开扣着的牌 / K 带着整串挪到空列
        for (int i = 0; i < 7; i++) {
            int from = TAB + i, up = n[from] - down[from];
            if (up <= 0 || down[from] == 0) continue;
            for (int j = 0; j < 7; j++) {
                int to = TAB + j;
                if (canMove(from, up, to)) return new int[]{from, up, to};
            }
        }
        // 3. 翻开的牌接到列上
        if (n[WASTE] > 0) {
            int c = top(WASTE);
            for (int j = 0; j < 7; j++) if (fitsTab(c, TAB + j)) return new int[]{WASTE, 1, TAB + j};
        }
        // 4. 挪一小串，让下面那张能进收牌区
        for (int i = 0; i < 7; i++) {
            int from = TAB + i, up = n[from] - down[from];
            for (int cnt = 1; cnt < up; cnt++) {
                int under = pile[from][n[from] - cnt - 1];
                if (!fitsFound(under, foundFor(under))) continue;
                for (int j = 0; j < 7; j++) if (canMove(from, cnt, TAB + j)) return new int[]{from, cnt, TAB + j};
            }
        }
        if (allowDraw && canDraw()) return new int[]{STOCK, 0, WASTE};
        return null;
    }

    /** 走不动了：没有有用的走法，牌库里也没有任何一张能放下去。 */
    boolean stuck() {
        if (won()) return false;
        if (hint(false) != null) return false;
        for (int p = STOCK; p <= WASTE; p++)
            for (int i = 0; i < n[p]; i++) {
                int c = pile[p][i];
                if (fitsFound(c, foundFor(c))) return false;
                for (int j = 0; j < 7; j++) if (fitsTab(c, TAB + j)) return false;
            }
        return true;
    }

    // ------------------------------------------------------------ 悔棋用的快照

    int[] save() {
        int[] s = new int[PILES * 2 + 52];
        int k = 0;
        for (int p = 0; p < PILES; p++) { s[k++] = n[p]; s[k++] = down[p]; }
        for (int p = 0; p < PILES; p++) for (int i = 0; i < n[p]; i++) s[k++] = pile[p][i];
        return s;
    }

    void load(int[] s) {
        int k = 0;
        for (int p = 0; p < PILES; p++) { n[p] = s[k++]; down[p] = s[k++]; }
        for (int p = 0; p < PILES; p++) for (int i = 0; i < n[p]; i++) pile[p][i] = s[k++];
    }

    int total() { int t = 0; for (int p = 0; p < PILES; p++) t += n[p]; return t; }
}
