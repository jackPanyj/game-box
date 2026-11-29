package com.jack.tvcalendar;

import java.util.Calendar;
import java.util.Random;

/** 日历数据和出题用的小函数（纯 Java）。日期一律交给 java.util.Calendar 算，不手写任何月份天数。 */
final class CalData {
    private CalData() { }

    /** 星期一排第一个（和中国的日历习惯一致）：下标 0 = 星期一，6 = 星期日。 */
    static final String[] WD = {"一", "二", "三", "四", "五", "六", "日"};
    static final String[] WDN = {"星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日"};
    static final String[] MONTH = {"一月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "十一月", "十二月"};
    static final String[] SEASON = {"春天", "夏天", "秋天", "冬天"};
    static final String[] PET_NAME = {"小熊", "小兔", "小猫", "小狗", "小鸡", "小鼠", "小狐", "小蛙"};
    /** 前天 昨天 明天 后天 对应的偏移。 */
    static final String[] DAY_WORD = {"前天", "昨天", "明天", "后天"};
    static final int[] DAY_OFF = {-2, -1, 1, 2};

    private static final Calendar CAL = Calendar.getInstance();

    /** month 从 1 开始。 */
    static int daysIn(int year, int month) {
        CAL.clear();
        CAL.set(year, month - 1, 1);
        return CAL.getActualMaximum(Calendar.DAY_OF_MONTH);
    }

    /** 星期几：0 = 星期一 … 6 = 星期日。 */
    static int weekdayOf(int year, int month, int day) {
        CAL.clear();
        CAL.set(year, month - 1, day);
        return (CAL.get(Calendar.DAY_OF_WEEK) + 5) % 7;
    }

    /** 这个月 1 号是星期几。 */
    static int firstWd(int year, int month) { return weekdayOf(year, month, 1); }

    /** 这个月第一个星期 wd 是几号。 */
    static int firstOf(int year, int month, int wd) { return 1 + (wd - firstWd(year, month) + 7) % 7; }

    /** 这个月一共有几个星期 wd。 */
    static int countWd(int year, int month, int wd) {
        int n = 0, days = daysIn(year, month);
        for (int d = 1; d <= days; d++) if (weekdayOf(year, month, d) == wd) n++;
        return n;
    }

    /** 0 春 1 夏 2 秋 3 冬（month 从 1 开始）。 */
    static int seasonOf(int month) {
        if (month >= 3 && month <= 5) return 0;
        if (month >= 6 && month <= 8) return 1;
        if (month >= 9 && month <= 11) return 2;
        return 3;
    }

    /** 生日大小：先比月再比日。 */
    static int dateKey(int month, int day) { return month * 100 + day; }

    /** 给 count 个互不相同、都不等于 ans 的随机数（0..range-1），加上 ans，放到 out 里并打乱，返回 ans 的位置。 */
    static int pick(int ans, int range, int n, Random r, int[] out) {
        out[0] = ans;
        int c = 1;
        while (c < n) {
            int v = r.nextInt(range);
            boolean dup = false;
            for (int i = 0; i < c; i++) if (out[i] == v) dup = true;
            if (!dup) out[c++] = v;
        }
        for (int i = n - 1; i > 0; i--) { int j = r.nextInt(i + 1); int t = out[i]; out[i] = out[j]; out[j] = t; }
        for (int i = 0; i < n; i++) if (out[i] == ans) return i;
        return -1;
    }

    /** 自测。返回 null 表示没问题。 */
    static String verify() {
        if (WD.length != 7 || WDN.length != 7 || MONTH.length != 12 || SEASON.length != 4 || PET_NAME.length != 8) return "表长度不对";
        String[] wantW = {"星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日"};
        for (int i = 0; i < 7; i++) if (!WDN[i].equals(wantW[i]) || !WDN[i].equals("星期" + WD[i])) return "星期名字不对 " + i;
        String[] wantM = {"一月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "十一月", "十二月"};
        for (int i = 0; i < 12; i++) if (!MONTH[i].equals(wantM[i])) return "月份名字不对 " + i;
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (String p : PET_NAME) if (!seen.add(p)) return "小动物重名";
        // 已知的几天：2024-02-29 是星期四，2026-01-01 是星期四，2000-01-01 是星期六，2023-12-31 是星期日
        if (weekdayOf(2024, 2, 29) != 3 || weekdayOf(2026, 1, 1) != 3 || weekdayOf(2000, 1, 1) != 5 || weekdayOf(2023, 12, 31) != 6) return "星期算错";
        int[] days = {31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};
        for (int y = 2000; y <= 2040; y++) {
            boolean leap = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0;
            for (int m = 1; m <= 12; m++) {
                int want = days[m - 1] + (m == 2 && leap ? 1 : 0);
                if (daysIn(y, m) != want) return "天数不对 " + y + "-" + m;
                int total = 0;
                for (int w = 0; w < 7; w++) {
                    int c = countWd(y, m, w);
                    if (c < 4 || c > 5) return "星期个数不对";
                    total += c;
                    int f = firstOf(y, m, w);
                    if (f < 1 || f > 7 || weekdayOf(y, m, f) != w) return "第一个星期几不对 " + y + "-" + m;
                }
                if (total != want) return "星期个数总和不对";
                for (int d = 2; d <= want; d++)
                    if (weekdayOf(y, m, d) != (weekdayOf(y, m, d - 1) + 1) % 7) return "星期没有连续 " + y + "-" + m + "-" + d;
            }
        }
        int[] sm = {3, 3, 3, 0, 0, 0, 1, 1, 1, 2, 2, 2};   // 12 1 2 → 冬 (3)
        for (int m = 1; m <= 12; m++) {
            int want = m == 12 || m <= 2 ? 3 : (m - 3) / 3;
            if (seasonOf(m) != want) return "季节不对 " + m;
        }
        Random r = new Random(5);
        int[] out = new int[4];
        for (int t = 0; t < 5000; t++) {
            int ans = r.nextInt(7), n = 2 + r.nextInt(3);
            int pos = pick(ans, 7, n, r, out);
            if (pos < 0 || out[pos] != ans) return "选项里没有答案";
            for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) if (out[i] == out[j]) return "选项重复";
        }
        return null;
    }
}
