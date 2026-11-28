package com.jack.tvtankrpg;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.Bundle;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Random;

/**
 * 坦克大冒险：原创的小小坦克 RPG（一两个小时能通关）。
 * 大地图上走路或开坦克（坦克进不了森林），村镇里有旅馆、道具店、车库和悬赏板；野外随机遇怪进入回合制战斗。
 * 打倒 5 只悬赏怪一路往前走，最后在乱糟糟城堡打败咕噜巨像。
 * 方向键走路 / 选菜单，OK 说话 / 确认；返回 / B / Start 打开暂停卡片，卡片上再按返回就存档退出。
 * 自动存档（换地图、打完仗、买东西）+ 旅馆存档，标题画面可以继续。
 * 宝宝模式（KidCare.baby()）：怪物更弱、金币翻倍、车库免费修理补炮弹、主炮不耗炮弹、发呆会自动战斗，存档单独存。
 */
public class TankRpgActivity extends Activity {
    private GameView game;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        KidCare.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        game = new GameView(this);
        setContentView(game);
    }

    @Override
    protected void onPause() {
        super.onPause();
        KidCare.pause();
        game.onLeave();
    }

    @Override
    protected void onResume() {
        super.onResume();
        KidCare.resume(this);
        game.onReturn();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE
                || keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_BUTTON_START) {
            if (event.getRepeatCount() == 0 && game.back()) finish();
            return true;
        }
        if (game.keyDown(keyCode, event.getRepeatCount())) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        game.keyUp(keyCode);
        return super.onKeyUp(keyCode, event);
    }

    private int padDir = -1;
    private static final int[] PAD_KEYS = {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT};

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                && e.getAction() == MotionEvent.ACTION_MOVE) {
            float x = e.getAxisValue(MotionEvent.AXIS_HAT_X), y = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
            if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) { x = e.getAxisValue(MotionEvent.AXIS_X); y = e.getAxisValue(MotionEvent.AXIS_Y); }
            int dir = -1;
            if (Math.max(Math.abs(x), Math.abs(y)) >= 0.5f) dir = Math.abs(x) > Math.abs(y) ? (x > 0 ? 1 : 3) : (y > 0 ? 2 : 0);
            if (dir != padDir) {
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);   // 摇杆松开 / 换方向：当成松键，走路才会停
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback, BattleScene.Host {
        private static final float W = Art.W, H = Art.H, Z = 80;   // Z：一格的边长（虚拟像素）
        private static final int TITLE = 0, WORLD = 1, BATTLE = 2, ENDING = 3;
        private static final int UI_NONE = 0, UI_DIALOG = 1, UI_MENU = 2;
        private static final int M_FIELD = 0, M_SHOP = 1, M_GARAGE = 2, M_INN = 3, M_BOUNTY = 4, M_ITEMS = 5, M_PARTY = 6;
        private static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};
        private static final float[] DIR_ANGLE = {-90, 0, 90, 180};

        private final Art a = new Art();
        private final Random rnd = new Random();
        private final SharedPreferences prefs;
        private final boolean baby = KidCare.baby();
        private final String saveKey = baby ? "save_baby" : "save";
        private final BattleScene battle;
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, paused;
        private long lastFrame;

        private GameState g;
        private int mode = TITLE;
        private float cardT, time, playAcc;
        // 标题
        private int titleSel;
        private boolean hasSave, confirmNew;
        private String saveInfo = "";
        // 走路
        private final boolean[] held = new boolean[4];
        private int lastDir = -1;
        private float px, py, vel, walk, tankAngle, bumpT;
        private int bumpDir;
        private boolean moving;
        private float camL, camT;
        private int stepsSince;
        // 界面
        private int ui = UI_NONE, menuType, menuSel, shopTown;
        private float uiT, menuSelY, menuPulse;
        private String[] menuRows = new String[0];
        private boolean[] menuOn = new boolean[0];
        private String menuTitle = "", menuNote = "";
        private final ArrayList<String> lines = new ArrayList<>();
        private int lineIdx;
        private float chars, blipT, dialogClose = -1;
        private Runnable dialogAfter;
        private String toast = "";
        private float toastT = 9;
        private String locName = "";
        private float locT = 9;
        private int lastRegion = -1;
        private float shownGold, goldPulse, shownCannon, shownArmor, shownEngine;
        // 转场：圆形遮罩收起 → 中间切换 → 张开
        private float transT = -1, transDur = 0.8f;
        private boolean transFlash;
        private Runnable transMid;
        private boolean transDone;
        // 结局
        private boolean endCard;
        private float endT;
        private Shader titleSky;
        private int titleSkyH = -1;
        private final Path iris = new Path();

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("tankrpg", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            battle = new BattleScene(a, this);
            refreshTitle();
            setFocusable(true);
        }

        // ============================================================ 流程

        private void refreshTitle() {
            GameState s = GameState.load(prefs.getString(saveKey, null));
            hasSave = s != null;
            titleSel = 0;
            confirmNew = false;
            if (s != null) saveInfo = "Lv " + s.lv + " · " + placeName(s, s.map, s.x, s.y) + " · 悬赏 " + Math.min(5, s.bossesDone()) + "/5";
            cardT = 0;
        }

        private static String placeName(GameState s, int map, int x, int y) {
            if (map != MapData.OVER) return MapData.MAP_NAME[map];
            switch (MapData.area(map, x, y)) {
                case 0: return "晨光草原";
                case 3: return "绿绿森林";
                case 4: return "沙沙沙漠";
                default: return "齿轮荒原";
            }
        }

        private void startGame(boolean fresh) {
            GameState s = fresh ? null : GameState.load(prefs.getString(saveKey, null));
            boolean intro = s == null;
            g = s != null ? s : GameState.fresh();
            mode = WORLD;
            ui = UI_NONE;
            paused = false;
            enterMap();
            stepsSince = 0;
            shownGold = g.gold;
            if (intro) {
                save();
                dialog(Data.INTRO, null);
            }
            sound(Sfx.OK);
        }

        /** 换地图之后：人物和镜头直接到位，显示地名，换音乐。 */
        private void enterMap() {
            px = g.x; py = g.y; moving = false; vel = 0;
            tankAngle = DIR_ANGLE[g.dir];
            snapCamera();
            lastRegion = -1;
            showLocation();
            updateMusic();
        }

        private void showLocation() {
            int region = g.map == MapData.OVER ? MapData.area(g.map, g.x, g.y) : 100 + g.map;
            if (region != lastRegion) {
                lastRegion = region;
                locName = placeName(g, g.map, g.x, g.y);
                locT = 0;
            }
        }

        private void save() {
            if (g == null) return;
            prefs.edit().putString(saveKey, g.save()).apply();
        }

        void onLeave() {
            hidden = true;
            if (mode == WORLD || mode == BATTLE) {
                if (!paused) { paused = true; cardT = 0; }
                save();
            }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; updateMusic(); kick(); }

        @Override
        public void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private int musicId() {
            if (mode == BATTLE) return battle.b != null && battle.b.boss ? Music.BOSS : Music.BATTLE;
            if (mode == WORLD && g != null && !MapData.isTown(g.map)) return Music.FIELD;
            return mode == TITLE ? Music.FIELD : Music.TOWN;
        }

        private void updateMusic() {
            if (music == null) return;
            if (!musicOn || hidden || paused) { music.pause(); return; }
            music.play(musicId());
        }

        // ============================================================ 输入

        boolean back() {
            if (paused) { save(); return true; }
            switch (mode) {
                case TITLE: return true;
                case ENDING:
                    if (endCard) { mode = TITLE; refreshTitle(); updateMusic(); }
                    else advanceDialog();
                    return false;
                case BATTLE:
                    if (battle.back()) return false;
                    break;
                default:
                    if (transT >= 0) return false;
                    if (ui == UI_DIALOG) { advanceDialog(); return false; }
                    if (ui == UI_MENU) { menuBack(); return false; }
            }
            paused = true; cardT = 0;
            save();
            sound(Sfx.CANCEL);
            updateMusic();
            return false;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        private static int dirOf(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: return 0;
                case KeyEvent.KEYCODE_DPAD_RIGHT: return 1;
                case KeyEvent.KEYCODE_DPAD_DOWN: return 2;
                case KeyEvent.KEYCODE_DPAD_LEFT: return 3;
                default: return -1;
            }
        }

        void keyUp(int k) {
            int d = dirOf(k);
            if (d >= 0) held[d] = false;
        }

        private int heldDir() {
            if (lastDir >= 0 && held[lastDir]) return lastDir;
            for (int i = 0; i < 4; i++) if (held[i]) return i;
            return -1;
        }

        boolean keyDown(int k, int repeat) {
            int d = dirOf(k);
            boolean ok = isOk(k);
            if (d < 0 && !ok) return false;
            if (d >= 0 && repeat == 0) { held[d] = true; lastDir = d; }
            if (paused) {
                if (repeat > 0) return true;
                if (ok) { paused = false; lastFrame = 0; sound(Sfx.OK); updateMusic(); }
                else toggles(d);
                return true;
            }
            switch (mode) {
                case TITLE:
                    if (repeat > 0) return true;
                    if (ok) titleOk();
                    else if (d == 1 || d == 3) {
                        if (hasSave) { titleSel = 1 - titleSel; confirmNew = false; sound(Sfx.MOVE); }
                    } else toggles(d);
                    return true;
                case ENDING:
                    if (repeat == 0 && ok) {
                        if (endCard) { if (endT > 1.2f) { mode = TITLE; refreshTitle(); updateMusic(); sound(Sfx.OK); } }
                        else advanceDialog();
                    }
                    return true;
                case BATTLE:
                    if (repeat > 0 && ok) return true;
                    if (transT >= 0) return true;
                    battle.key(k, ok);
                    return true;
                default:
                    if (transT >= 0) return true;
                    if (ui == UI_DIALOG) { if (ok && repeat == 0) advanceDialog(); return true; }
                    if (ui == UI_MENU) { menuKey(d, ok, repeat); return true; }
                    if (ok && repeat == 0 && !moving) interact();
                    return true;
            }
        }

        private void toggles(int d) {
            if (d == 0) { musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.MOVE); updateMusic(); }
            else if (d == 2) { soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.MOVE); }
        }

        private void titleOk() {
            if (!hasSave) { startGame(true); return; }
            if (titleSel == 0) { startGame(false); return; }
            if (!confirmNew) { confirmNew = true; sound(Sfx.MOVE); return; }   // 重新开始要再按一次确认
            prefs.edit().remove(saveKey).apply();
            startGame(true);
        }

        // ============================================================ 对话

        private void dialog(String[] ls, Runnable after) {
            lines.clear();
            for (String l : ls) lines.add(l);
            openDialog(after);
        }

        private void openDialog(Runnable after) {
            lineIdx = 0; chars = 0; dialogClose = -1;
            dialogAfter = after;
            ui = UI_DIALOG; uiT = 0;
        }

        private String lineText(int i) {
            String l = lines.get(i);
            int bar = l.indexOf('|');
            return bar >= 0 ? l.substring(bar + 1) : l;
        }

        private String lineName(int i) {
            String l = lines.get(i);
            int bar = l.indexOf('|');
            return bar > 0 ? l.substring(0, bar) : "";
        }

        private void advanceDialog() {
            if (ui != UI_DIALOG || dialogClose >= 0 || lines.isEmpty()) return;
            String t = lineText(lineIdx);
            if (chars < t.length()) { chars = t.length(); return; }   // 先把这句显示完
            sound(Sfx.BLIP);
            if (lineIdx + 1 < lines.size()) { lineIdx++; chars = 0; return; }
            dialogClose = 0;   // 收起动画结束后再执行后续
        }

        private void finishDialog() {
            ui = UI_NONE;
            dialogClose = -1;
            Runnable r = dialogAfter;
            dialogAfter = null;
            if (r != null) r.run();
        }

        private void say(String text) { dialog(new String[]{text}, null); }

        private void showToast(String s) { toast = s; toastT = 0; }

        // ============================================================ 地图上的互动

        private void interact() {
            int fx = g.x + DX[g.dir], fy = g.y + DY[g.dir];
            int n = MapData.npcAt(g.map, fx, fy, g.flags);
            char t = MapData.tile(g.map, fx, fy);
            if (n < 0 && t == 'k') {   // 隔着柜台和店员说话
                for (int e = -1; e <= 1 && n < 0; e++) n = MapData.npcAt(g.map, fx + e, fy - 1, g.flags);
            }
            if (n >= 0) { talk(n); return; }
            if (MapData.isTown(g.map) && t == 'B') { openMenu(M_BOUNTY); return; }
            int ch = MapData.chestAt(g.map, fx, fy);
            if (ch >= 0) { openChest(ch); return; }
            int bs = MapData.bossAt(g.map, fx, fy, g.flags);
            if (bs >= 0) { bossMeet(bs); return; }
            openMenu(M_FIELD);
        }

        private void talk(int n) {
            int[] npc = MapData.NPCS[n];
            sound(Sfx.BLIP);
            switch (npc[4]) {
                case MapData.R_INN: openMenu(M_INN); return;
                case MapData.R_SHOP: shopTown = npc[0]; openMenu(M_SHOP); return;
                case MapData.R_GARAGE: shopTown = npc[0]; openMenu(M_GARAGE); return;
                case MapData.R_FRIEND:
                    dialog(Data.TALK[npc[5]], new Runnable() {
                        @Override public void run() {
                            g.flags |= GameState.F_FRIEND;
                            g.friendHp = g.friendMax();
                            sound(Sfx.LEVEL);
                            showToast("🔧 小美会在战斗里帮忙修坦克！");
                            save();
                        }
                    });
                    return;
                default:
                    dialog(Data.TALK[npc[5]], null);
            }
        }

        private void openChest(int i) {
            if ((g.chests & (1 << i)) != 0) { showToast("宝箱已经空啦"); sound(Sfx.BUMP); return; }
            g.chests |= 1 << i;
            int[] c = MapData.CHESTS[i];
            String got;
            if (c[3] < 0) { g.gold += c[4]; got = "💰 " + c[4] + " 金币"; }
            else { g.items[c[3]] += c[4]; got = Data.ITEM_ICON[c[3]] + " " + Data.ITEM_NAME[c[3]] + " ×" + c[4]; }
            sound(Sfx.CHEST);
            say("|打开宝箱，得到 " + got + "！");
            save();
        }

        private void bossMeet(final int bi) {
            final int idx = MapData.BOSSES[bi][3];
            sound(Sfx.ROAR);
            String[] ls = idx == 5 ? new String[]{Data.TALK[12][0], Data.TALK[12][1], Data.BOSS_HELLO[5]} : new String[]{Data.BOSS_HELLO[idx]};
            dialog(ls, new Runnable() {
                @Override public void run() {
                    int[] b = MapData.BOSSES[bi];
                    startBattle(new int[]{Data.BOSS_FIRST + idx}, Math.max(0, MapData.area(b[0], b[1], b[2])));
                }
            });
        }

        // ============================================================ 走路

        private void updateWorld(float dt) {
            boolean control = ui == UI_NONE && transT < 0;
            int hd = control ? heldDir() : -1;
            if (!moving && hd >= 0) tryStep(hd);
            if (moving) {
                float vmax = g.inTank ? 6.2f : 4.4f, acc = vmax * 7, dec = vmax * 8;
                float remain = Math.abs(g.x - px) + Math.abs(g.y - py);
                int nd = heldDir();
                boolean cont = control && nd == g.dir && MapData.canEnter(g.map, g.x + DX[nd], g.y + DY[nd], g.inTank, g.flags);
                vel = Math.min(vmax, vel + acc * dt);
                if (!cont) vel = Math.min(vel, (float) Math.sqrt(2 * dec * remain) + 0.6f);   // 快到了就减速，停得软
                float step = vel * dt;
                walk += step;
                if (step >= remain) {
                    px = g.x; py = g.y;
                    moving = false;
                    arrive();
                    if (cont && ui == UI_NONE && transT < 0 && !moving) tryStep(nd);
                    if (!moving) vel = cont ? vel : 0;
                } else {
                    px += Math.signum(g.x - px) * step;
                    py += Math.signum(g.y - py) * step;
                }
            } else vel = 0;
            // 坦克炮塔转向：缓动转过去
            float diff = DIR_ANGLE[g.dir] - tankAngle;
            while (diff > 180) diff -= 360;
            while (diff < -180) diff += 360;
            tankAngle += diff * Math.min(1, dt * 12);
            bumpT = Math.max(0, bumpT - dt);
            // 镜头缓动跟随
            camTarget();
            camL += (camTL - camL) * Math.min(1, dt * 7);
            camT += (camTT - camT) * Math.min(1, dt * 7);
        }

        private float camTL, camTT;

        private void camTarget() {
            float mw = MapData.w(g.map) * Z, mh = MapData.h(g.map) * Z;
            float l = (px + 0.5f) * Z - W / 2, t = (py + 0.5f) * Z - H / 2;
            l = mw <= W ? (mw - W) / 2 : Math.max(0, Math.min(mw - W, l));
            t = mh <= H ? (mh - H) / 2 : Math.max(0, Math.min(mh - H, t));
            camTL = l; camTT = t;
        }

        private void snapCamera() { camTarget(); camL = camTL; camT = camTT; }

        private void tryStep(int d) {
            if (g.dir != d) g.dir = d;
            int nx = g.x + DX[d], ny = g.y + DY[d];
            int bs = MapData.bossAt(g.map, nx, ny, g.flags);
            if (bs >= 0) { held[d] = false; bossMeet(bs); return; }
            int ch = MapData.chestAt(g.map, nx, ny);
            if (ch >= 0 && (g.chests & (1 << ch)) == 0) { held[d] = false; openChest(ch); return; }
            if (!MapData.canEnter(g.map, nx, ny, g.inTank, g.flags)) {
                if (bumpT <= 0) {
                    bumpT = 0.25f; bumpDir = d;
                    sound(Sfx.BUMP);
                    if (g.inTank && g.map == MapData.OVER && MapData.tile(g.map, nx, ny) == 'f') showToast("🌲 坦克开不进森林，按 OK 选「下车」走过去吧");
                }
                return;
            }
            g.x = nx; g.y = ny;
            moving = true;
        }

        private void arrive() {
            stepsSince++;
            if (g.inTank) { g.tankMap = g.map; g.tankX = g.x; g.tankY = g.y; }
            else if (stepsSince % 2 == 0) sound(Sfx.STEP);
            int[] w = MapData.warpAt(g.map, g.x, g.y);
            if (w != null) { warp(w); return; }
            if (!g.inTank && g.tankMap == g.map && g.tankX == g.x && g.tankY == g.y && !MapData.isTown(g.map)) {
                g.inTank = true;
                sound(Sfx.ENGINE);
                showToast("🛡 上车！出发～");
            }
            if (g.map == MapData.OVER) showLocation();
            int odds = MapData.encounterOdds(g.map, MapData.tile(g.map, g.x, g.y));
            if (baby) odds = odds * 3 / 2;
            if (odds > 0 && stepsSince >= 6 && rnd.nextInt(odds) == 0) {
                int area = MapData.area(g.map, g.x, g.y);
                held[0] = held[1] = held[2] = held[3] = false;
                startBattle(Battle.rollGroup(area, rnd, baby), area);
            }
        }

        private void warp(final int[] w) {
            sound(Sfx.WARP);
            held[0] = held[1] = held[2] = held[3] = false;
            transition(0.6f, false, new Runnable() {
                @Override public void run() {
                    int to = w[3];
                    if (MapData.isTown(to)) {
                        g.inTank = false;   // 坦克停在村口
                    } else if (MapData.isTown(g.map) && to == MapData.OVER) {
                        int gx = MapData.TOWN_GATE_X[g.map], gy = MapData.TOWN_GATE_Y[g.map];
                        boolean atGate = g.tankMap == MapData.OVER && g.tankX == gx && g.tankY == gy;
                        boolean far = g.tankMap != MapData.OVER || Math.abs(g.tankX - gx) + Math.abs(g.tankY - gy) > 10;
                        if (atGate || far) {
                            if (far) showToast("🔧 车库师傅把圆圆号开到村口啦！");
                            g.tankMap = MapData.OVER; g.tankX = gx; g.tankY = gy;
                            g.inTank = true;
                        }
                    }
                    g.map = to; g.x = w[4]; g.y = w[5];
                    if (g.inTank) { g.tankMap = g.map; g.tankX = g.x; g.tankY = g.y; }
                    if (MapData.isTown(to)) g.dir = 0;
                    stepsSince = 0;
                    enterMap();
                    save();
                }
            });
        }

        // ============================================================ 战斗

        private void startBattle(final int[] ids, final int area) {
            sound(Sfx.ALARM);
            moving = false; px = g.x; py = g.y;
            transition(0.9f, true, new Runnable() {
                @Override public void run() {
                    battle.start(g, ids, area, baby);
                    mode = BATTLE;
                    updateMusic();
                }
            });
        }

        @Override
        public void battleOver(final int outcome, final Battle b) {
            transition(0.8f, false, new Runnable() {
                @Override public void run() {
                    mode = WORLD;
                    stepsSince = 0;
                    if (outcome == 2) {
                        // 回到最后住过的旅馆，休息一下再出发
                        int lost = baby ? 0 : g.gold / 4;
                        g.gold -= lost;
                        g.map = g.innTown; g.x = 3; g.y = 5; g.dir = 0;
                        g.healHumans();
                        g.tankHp = baby ? g.tankMax() : Math.max(g.tankHp, g.tankMax() / 2);
                        g.inTank = false;
                        g.tankMap = MapData.OVER; g.tankX = MapData.TOWN_GATE_X[g.innTown]; g.tankY = MapData.TOWN_GATE_Y[g.innTown];
                        enterMap();
                        save();
                        dialog(lost > 0 ? new String[]{"|差一点点！大家回旅馆睡了一觉。", "|掉了 " + lost + " 金币……休息好了再出发吧！"}
                                : new String[]{"|差一点点！大家回旅馆睡了一觉。", "|休息好了，再出发吧！"}, null);
                        return;
                    }
                    enterMapKeepCamera();
                    if (outcome == 1 && b.boss) {
                        final int idx = b.bossIdx;
                        g.flags |= 1 << idx;
                        if (idx == 0) { g.flags |= GameState.F_DOG; g.dogHp = g.dogMax(); }
                        save();
                        ArrayList<String> ls = new ArrayList<>();
                        for (String l : Data.BOSS_BYE[idx]) ls.add(l);
                        if (idx < 5) ls.add("|悬赏金 " + b.gainGold + " 金币到手！（" + g.bossesDone() + "/5）");
                        lines.clear();
                        lines.addAll(ls);
                        openDialog(idx == 5 ? new Runnable() { @Override public void run() { startEnding(); } } : null);
                        sound(Sfx.COIN);
                    } else save();
                }
            });
        }

        private void enterMapKeepCamera() {
            px = g.x; py = g.y; moving = false; vel = 0;
            snapCamera();
            updateMusic();
        }

        private void startEnding() {
            g.flags |= GameState.F_FINAL | GameState.F_CLEAR;
            transition(1.0f, false, new Runnable() {
                @Override public void run() {
                    mode = ENDING;
                    endCard = false; endT = 0;
                    // 通关后从齿轮城旅馆继续逛
                    g.map = MapData.TOWN4; g.x = 3; g.y = 5; g.dir = 0; g.innTown = 4; g.inTank = false;
                    g.tankMap = MapData.OVER; g.tankX = MapData.TOWN_GATE_X[4]; g.tankY = MapData.TOWN_GATE_Y[4];
                    g.healHumans();
                    save();
                    updateMusic();
                    dialog(Data.ENDING, new Runnable() {
                        @Override public void run() { endCard = true; endT = 0; cardT = 0; sound(Sfx.WIN); }
                    });
                }
            });
        }

        // ============================================================ 菜单

        private void openMenu(int type) {
            menuType = type; menuSel = 0; uiT = 0; menuNote = "";
            ui = UI_MENU;
            shownCannon = g.cannon; shownArmor = g.armor; shownEngine = g.engine;
            refreshMenu();
            menuSelY = menuSel;
            sound(Sfx.OK);
        }

        private int townIndex() { return MapData.isTown(g.map) ? g.map : 1; }

        private int repairCost() { return baby ? 0 : (g.tankMax() - g.tankHp + 1) / 2; }

        private void refreshMenu() {
            switch (menuType) {
                case M_FIELD: {
                    boolean canExit = g.inTank && !MapData.isTown(g.map);
                    menuTitle = "菜单";
                    menuRows = canExit ? new String[]{"🚶 下车", "📋 队伍", "🎒 道具", "✖ 关闭"} : new String[]{"📋 队伍", "🎒 道具", "✖ 关闭"};
                    menuOn = canExit ? new boolean[]{true, true, true, true} : new boolean[]{true, true, true};
                    break;
                }
                case M_ITEMS: {
                    menuTitle = "道具";
                    menuRows = new String[5]; menuOn = new boolean[5];
                    for (int i = 0; i < 4; i++) {
                        menuRows[i] = Data.ITEM_ICON[i] + " " + Data.ITEM_NAME[i] + " ×" + g.items[i] + "　" + Data.ITEM_DESC[i];
                        menuOn[i] = g.items[i] > 0;
                    }
                    menuRows[4] = "↩ 返回"; menuOn[4] = true;
                    break;
                }
                case M_SHOP: {
                    int[] list = Data.SHOP[townIndex()];
                    menuTitle = "道具店";
                    menuRows = new String[list.length + 1]; menuOn = new boolean[list.length + 1];
                    for (int i = 0; i < list.length; i++) {
                        int it = list[i];
                        menuRows[i] = Data.ITEM_ICON[it] + " " + Data.ITEM_NAME[it] + "　" + Data.ITEM_PRICE[it] + " 金币　有 " + g.items[it] + " 个";
                        menuOn[i] = g.gold >= Data.ITEM_PRICE[it];
                    }
                    menuRows[list.length] = "👋 再见"; menuOn[list.length] = true;
                    break;
                }
                case M_GARAGE: {
                    int cap = Data.TOWN_CAP[townIndex()];
                    menuTitle = "车库";
                    menuRows = new String[5]; menuOn = new boolean[5];
                    int rc = repairCost();
                    boolean full = g.tankHp >= g.tankMax();
                    menuRows[0] = full && !(baby && g.shells < 30) ? "🔧 修理（已经好好的）" : "🔧 修理" + (baby ? (full ? "　补满炮弹" : "　免费") : "　" + rc + " 金币");
                    menuOn[0] = (!full && g.gold >= rc) || (baby && (!full || g.shells < 30));
                    int[] lv = {g.cannon, g.armor, g.engine};
                    String[] names = {"主炮", "装甲", "引擎"};
                    String[][] tier = {Data.CANNON_NAME, Data.ARMOR_NAME, Data.ENGINE_NAME};
                    for (int i = 0; i < 3; i++) {
                        if (lv[i] >= Data.MAX_LV) { menuRows[i + 1] = "⭐ " + names[i] + " " + tier[i][lv[i] - 1] + "　满级啦"; menuOn[i + 1] = false; }
                        else if (lv[i] >= cap) { menuRows[i + 1] = "🔒 " + names[i] + " Lv" + lv[i] + "　这里只能升到 Lv" + cap; menuOn[i + 1] = false; }
                        else {
                            int p = Data.upPrice(lv[i]);
                            menuRows[i + 1] = "⬆ " + names[i] + " → " + tier[i][lv[i]] + "　" + p + " 金币";
                            menuOn[i + 1] = g.gold >= p;
                        }
                    }
                    menuRows[4] = "👋 离开"; menuOn[4] = true;
                    break;
                }
                case M_INN: {
                    int price = baby ? 0 : Data.innPrice(townIndex());
                    menuTitle = "旅馆";
                    menuRows = new String[]{"🛏 住一晚 · 存档" + (price > 0 ? "　" + price + " 金币" : "　免费"), "👋 不用了"};
                    menuOn = new boolean[]{g.gold >= price, true};
                    break;
                }
                case M_BOUNTY: {
                    menuTitle = "悬赏单";
                    menuRows = new String[6]; menuOn = new boolean[6];
                    for (int i = 0; i < 5; i++) {
                        int id = Data.BOSS_FIRST + i;
                        boolean done = g.bossDone(i);
                        menuRows[i] = (done ? "⭐ " : "❓ ") + Data.M_NAME[id] + "　" + (done ? "已完成！" : "悬赏 " + Data.M_GOLD[id] * (baby ? 2 : 1) + " 金币");
                        menuOn[i] = !done;
                    }
                    menuRows[5] = "✖ 关闭"; menuOn[5] = true;
                    break;
                }
                case M_PARTY:
                    menuTitle = "队伍";
                    menuRows = new String[]{"✖ 关闭"}; menuOn = new boolean[]{true};
                    break;
            }
            menuSel = Math.max(0, Math.min(menuRows.length - 1, menuSel));
        }

        private void menuBack() {
            sound(Sfx.CANCEL);
            if (menuType == M_ITEMS || menuType == M_PARTY) { int keep = menuType == M_ITEMS ? (g.inTank && !MapData.isTown(g.map) ? 2 : 1) : (g.inTank && !MapData.isTown(g.map) ? 1 : 0); openMenu(M_FIELD); menuSel = keep; menuSelY = keep; return; }
            ui = UI_NONE;
        }

        private void menuKey(int d, boolean ok, int repeat) {
            if (d == 0 || d == 2) {
                int n = menuRows.length;
                int ns = (menuSel + (d == 0 ? n - 1 : 1)) % n;
                if (repeat > 0 && (ns == 0 && d == 2 || ns == n - 1 && d == 0)) return;   // 按住时不绕圈
                menuSel = ns; menuNote = "";
                sound(Sfx.MOVE);
                return;
            }
            if (!ok || repeat > 0) return;
            int last = menuRows.length - 1;
            switch (menuType) {
                case M_FIELD: {
                    boolean canExit = g.inTank && !MapData.isTown(g.map);
                    int sel = canExit ? menuSel : menuSel + 1;
                    if (sel == 0) {
                        g.inTank = false;
                        ui = UI_NONE;
                        sound(Sfx.OK);
                        showToast("🚶 下车啦！走回坦克上就能再上车");
                    } else if (sel == 1) openMenu(M_PARTY);
                    else if (sel == 2) openMenu(M_ITEMS);
                    else menuBack();
                    return;
                }
                case M_ITEMS:
                    if (menuSel == last) { menuBack(); return; }
                    useFieldItem(menuSel);
                    return;
                case M_PARTY: menuBack(); return;
                case M_BOUNTY: ui = UI_NONE; sound(Sfx.CANCEL); return;
                case M_SHOP: {
                    if (menuSel == last) { ui = UI_NONE; sound(Sfx.CANCEL); return; }
                    int it = Data.SHOP[townIndex()][menuSel];
                    if (g.gold < Data.ITEM_PRICE[it]) { menuNote = "金币不够哦～"; sound(Sfx.BUMP); return; }
                    g.gold -= Data.ITEM_PRICE[it];
                    g.items[it]++;
                    menuPulse = 1; goldPulse = 1;
                    menuNote = "买了 " + Data.ITEM_NAME[it] + "！";
                    sound(Sfx.COIN);
                    refreshMenu();
                    save();
                    return;
                }
                case M_INN: {
                    if (menuSel == 1) { ui = UI_NONE; sound(Sfx.CANCEL); return; }
                    int price = baby ? 0 : Data.innPrice(townIndex());
                    if (g.gold < price) { menuNote = "金币不够哦～"; sound(Sfx.BUMP); return; }
                    g.gold -= price;
                    ui = UI_NONE;
                    transition(1.4f, false, new Runnable() {
                        @Override public void run() {
                            g.healHumans();
                            g.innTown = townIndex();
                            save();
                            sound(Sfx.HEAL);
                            dialog(new String[]{"旅馆老板|早上好！大家都精神饱满！", "|存档好啦！"}, null);
                        }
                    });
                    return;
                }
                case M_GARAGE: garageOk(); return;
            }
        }

        private void garageOk() {
            if (menuSel == 4) { ui = UI_NONE; sound(Sfx.CANCEL); return; }
            if (menuSel == 0) {
                boolean full = g.tankHp >= g.tankMax();
                if (full && !(baby && g.shells < 30)) { menuNote = "圆圆号好好的，不用修～"; sound(Sfx.BUMP); return; }
                int rc = repairCost();
                if (g.gold < rc) { menuNote = "金币不够哦～"; sound(Sfx.BUMP); return; }
                g.gold -= rc;
                g.tankHp = g.tankMax();
                if (baby) g.shells = Math.max(g.shells, 30);
                menuNote = baby ? "修好啦，炮弹也补满了！" : "修好啦，圆圆号闪闪发亮！";
                goldPulse = 1; menuPulse = 1;
                sound(Sfx.HEAL);
                refreshMenu();
                save();
                return;
            }
            int which = menuSel - 1;
            int lv = which == 0 ? g.cannon : which == 1 ? g.armor : g.engine;
            int cap = Data.TOWN_CAP[townIndex()];
            if (lv >= Data.MAX_LV) { menuNote = "已经满级啦！"; sound(Sfx.BUMP); return; }
            if (lv >= cap) { menuNote = "去下一个城镇的车库，能升得更高！"; sound(Sfx.BUMP); return; }
            int p = Data.upPrice(lv);
            if (g.gold < p) { menuNote = "还差 " + (p - g.gold) + " 金币，多打几只怪吧！"; sound(Sfx.BUMP); return; }
            g.gold -= p;
            if (which == 0) g.cannon++;
            else if (which == 1) { int before = g.tankMax(); g.armor++; g.tankHp += g.tankMax() - before; }
            else g.engine++;
            menuNote = new String[]{"主炮", "装甲", "引擎"}[which] + "升级啦！";
            goldPulse = 1; menuPulse = 1;
            sound(Sfx.LEVEL);
            refreshMenu();
            save();
        }

        private void useFieldItem(int it) {
            if (g.items[it] <= 0) { menuNote = "没有这个道具啦"; sound(Sfx.BUMP); return; }
            switch (it) {
                case Data.IT_REPAIR: case Data.IT_BIGREPAIR:
                    if (g.tankHp >= g.tankMax()) { menuNote = "坦克好好的，不用修～"; sound(Sfx.BUMP); return; }
                    g.tankHp = Math.min(g.tankMax(), g.tankHp + (it == Data.IT_BIGREPAIR ? g.tankMax() : Math.max(60, g.tankMax() / 2)));
                    menuNote = "坦克修好了！";
                    break;
                case Data.IT_RICE:
                    if (g.heroHp >= g.heroMax() && g.friendHp >= g.friendMax() && g.dogHp >= g.dogMax()) { menuNote = "大家都很精神～"; sound(Sfx.BUMP); return; }
                    g.heroHp = Math.min(g.heroMax(), g.heroHp + g.heroMax() / 2);
                    g.friendHp = Math.min(g.friendMax(), g.friendHp + g.friendMax() / 2);
                    g.dogHp = Math.min(g.dogMax(), g.dogHp + g.dogMax() / 2);
                    menuNote = "好吃！大家恢复了体力";
                    break;
                default:
                    if (g.shells >= g.shellMax()) { menuNote = "炮弹装满啦"; sound(Sfx.BUMP); return; }
                    g.shells = Math.min(g.shellMax(), g.shells + 10);
                    menuNote = "装上了 10 发炮弹！";
            }
            g.items[it]--;
            menuPulse = 1;
            sound(Sfx.HEAL);
            refreshMenu();
            save();
        }

        // ============================================================ 转场

        private void transition(float dur, boolean flash, Runnable mid) {
            transT = 0; transDur = dur; transFlash = flash; transMid = mid; transDone = false;
        }

        private void updateTrans(float dt) {
            if (transT < 0) return;
            transT += dt;
            if (!transDone && transT >= transDur / 2) {
                transDone = true;
                Runnable r = transMid;
                transMid = null;
                if (r != null) r.run();
            }
            if (transT >= transDur) transT = -1;
        }

        // ============================================================ 帧循环

        private void kick() {
            if (!frameScheduled && !hidden) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
        }

        @Override
        protected void onAttachedToWindow() { super.onAttachedToWindow(); kick(); }

        @Override
        protected void onDetachedFromWindow() {
            Choreographer.getInstance().removeFrameCallback(this);
            frameScheduled = false;
            if (sfx != null) { sfx.release(); sfx = null; }
            if (music != null) { music.release(); music = null; }
            super.onDetachedFromWindow();
        }

        @Override
        public void doFrame(long nanos) {
            frameScheduled = false;
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.033f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            a.time = time;
            cardT = Math.min(1, cardT + dt / 0.4f);
            toastT += dt;
            locT += dt;
            goldPulse = Math.max(0, goldPulse - dt * 4);
            menuPulse = Math.max(0, menuPulse - dt * 4);
            if (paused) return;
            if (g != null) {
                shownGold += (g.gold - shownGold) * Math.min(1, dt * 8);
                if (Math.abs(g.gold - shownGold) < 0.5f) shownGold = g.gold;
                shownCannon += (g.cannon - shownCannon) * Math.min(1, dt * 6);
                shownArmor += (g.armor - shownArmor) * Math.min(1, dt * 6);
                shownEngine += (g.engine - shownEngine) * Math.min(1, dt * 6);
                if (mode == WORLD || mode == BATTLE) {
                    playAcc += dt;
                    while (playAcc >= 1) { playAcc -= 1; g.playSec++; }
                }
            }
            updateTrans(dt);
            uiT = Math.min(1, uiT + dt / 0.35f);
            menuSelY += (menuSel - menuSelY) * Math.min(1, dt * 16);
            if (ui == UI_DIALOG) {
                if (dialogClose >= 0) {
                    dialogClose += dt;
                    if (dialogClose >= 0.22f) finishDialog();
                } else if (!lines.isEmpty()) {
                    int before = (int) chars;
                    chars = Math.min(lineText(lineIdx).length(), chars + dt * 26);
                    blipT -= dt;
                    if ((int) chars != before && blipT <= 0) { blipT = 0.09f; sound(Sfx.BLIP); }
                }
            }
            switch (mode) {
                case WORLD: updateWorld(dt); break;
                case BATTLE: if (transT < 0 || transDone) battle.update(dt); break;
                case ENDING: endT += dt; break;
                default:
            }
        }

        // ============================================================ 绘制

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            a.s = Math.max(w / W, h / H);
            a.ox = (w - W * a.s) / 2; a.oy = (h - H * a.s) / 2;
            a.paint.setShader(null);
            switch (mode) {
                case TITLE: drawTitle(c, w, h); break;
                case BATTLE: battle.draw(c, w, h); drawBabyPill(c, h); break;
                case ENDING: drawEnding(c, w, h); break;
                default: drawWorld(c, w, h); drawHud(c, w, h);
            }
            if (ui == UI_MENU && mode == WORLD) drawMenu(c, w, h);
            if (ui == UI_DIALOG) drawDialog(c, w, h);
            drawToast(c, w);
            drawTrans(c, w, h);
            if (paused) drawPause(c, w, h);
        }

        // ------------------------------------------------------------ 地图
        private void drawWorld(Canvas c, int w, int h) {
            a.paint.setColor(MapData.isCave(g.map) ? Color.rgb(30, 22, 34) : g.map == MapData.OVER ? Color.rgb(79, 171, 230) : Color.rgb(46, 125, 50));
            c.drawRect(0, 0, w, h, a.paint);
            float bx = 0, by = 0;
            if (bumpT > 0) { float k = (float) Math.sin(bumpT / 0.25f * Math.PI) * 6; bx = DX[bumpDir] * k; by = DY[bumpDir] * k; }
            int x0 = (int) Math.floor(camL / Z) - 1, y0 = (int) Math.floor(camT / Z) - 1;
            int x1 = (int) Math.ceil((camL + W) / Z) + 1, y1 = (int) Math.ceil((camT + H) / Z) + 1;
            float z = Z * a.s;
            for (int ty = y0; ty <= y1; ty++) {
                for (int tx = x0; tx <= x1; tx++) {
                    char t = MapData.tile(g.map, tx, ty);
                    a.tile(c, g.map, t, tx, ty, a.X(tx * Z - camL), a.Y(ty * Z - camT), z);
                }
            }
            if (MapData.isTown(g.map)) drawShopSigns(c);
            // 宝箱
            for (int i = 0; i < MapData.CHESTS.length; i++) {
                int[] ch = MapData.CHESTS[i];
                if (ch[0] != g.map || !visible(ch[1], ch[2])) continue;
                entity(c, ch[1], ch[2], 0.8f);
                a.chest(c, (g.chests & (1 << i)) != 0);
                c.restore();
            }
            // 人物和悬赏怪
            for (int i = 0; i < MapData.NPCS.length; i++) {
                int[] n = MapData.NPCS[i];
                if (n[0] != g.map || !visible(n[1], n[2])) continue;
                if (n[4] == MapData.R_FRIEND && g.has(GameState.F_FRIEND)) continue;
                entity(c, n[1], n[2], 0.78f);
                c.translate(0, 40);
                a.npc(c, n[3], time + i);
                c.restore();
            }
            for (int[] bo : MapData.BOSSES) {
                if (bo[0] != g.map || g.bossDone(bo[3]) || !visible(bo[1], bo[2])) continue;
                int id = Data.BOSS_FIRST + bo[3];
                entity(c, bo[1], bo[2], bo[3] == 5 ? 0.3f : 0.5f);
                c.translate(0, bo[3] == 5 ? 130 : 80);
                a.monster(c, Data.M_KIND[id], Data.M_COLOR[id], time);
                c.restore();
                // 悬赏标记：上下浮动
                float fy = bo[2] * Z - camT - 40 - Math.abs((float) Math.sin(time * 3)) * 10;
                a.pill(c, a.X(bo[1] * Z - camL + Z / 2), a.Y(fy), bo[3] == 5 ? "👑 大魔王" : "⭐ 悬赏", 24 * a.s, Color.WHITE, 1, 0, Color.argb(200, 229, 57, 53));
            }
            // 停着的坦克
            if (!g.inTank && g.tankMap == g.map && visible(g.tankX, g.tankY)) {
                entity(c, g.tankX, g.tankY, 0.8f);
                a.tankTop(c, -90, 0, false, g.armor, g.cannon, g.tankHp <= 0);
                c.restore();
            }
            // 小星 / 开着坦克的小星
            c.save();
            c.translate(a.X(px * Z - camL + Z / 2 + bx), a.Y(py * Z - camT + Z / 2 + by));
            if (g.inTank) {
                c.scale(a.s * 0.82f, a.s * 0.82f);
                a.tankTop(c, tankAngle, walk * 1.5f, true, g.armor, g.cannon, g.tankHp <= 0);
            } else {
                c.scale(a.s * 0.72f, a.s * 0.72f);
                c.translate(0, 48);
                a.hero(c, g.dir, moving ? walk : 0);
            }
            c.restore();
            // 洞里四周暗一点
            if (MapData.isCave(g.map)) {
                a.paint.setColor(Color.argb(70, 0, 0, 20));
                c.drawRect(0, 0, w, h, a.paint);
            }
        }

        private boolean visible(int tx, int ty) {
            float x = tx * Z - camL, y = ty * Z - camT;
            return x > -2 * Z && x < W + Z && y > -2 * Z && y < H + 2 * Z;
        }

        /** 把画布移到某一格中间并缩放，调用方画完要 restore。 */
        private void entity(Canvas c, int tx, int ty, float k) {
            c.save();
            c.translate(a.X(tx * Z - camL + Z / 2), a.Y(ty * Z - camT + Z / 2));
            c.scale(a.s * k, a.s * k);
        }

        private void drawShopSigns(Canvas c) {
            sign(c, 4, 2, "旅馆", Color.rgb(255, 183, 77));
            sign(c, 16, 2, "道具", Color.rgb(102, 187, 106));
            sign(c, 4, 8, "车库", Color.rgb(100, 181, 246));
        }

        private void sign(Canvas c, float cx, float ty, String s, int color) {
            float x = a.X(cx * Z - camL), y = a.Y(ty * Z - camT + 20);
            a.paint.setColor(color);
            a.rect.set(x - 60 * a.s, y - 26 * a.s, x + 60 * a.s, y + 22 * a.s);
            c.drawRoundRect(a.rect, 12 * a.s, 12 * a.s, a.paint);
            a.text.setTextSize(30 * a.s);
            a.text.setColor(Color.WHITE);
            c.drawText(s, x, y + 10 * a.s, a.text);
        }

        // ------------------------------------------------------------ HUD
        private void drawHud(Canvas c, int w, int h) {
            float size = h * 0.036f, cy = h * 0.06f, left = w * 0.025f, gap = size * 0.5f;
            String lv = "Lv " + g.lv;
            String gold = "💰 " + Math.round(shownGold);
            String tank = "🛡 " + g.tankHp + "/" + g.tankMax();
            float wl = Math.max(a.pw("Lv 88", size), a.pw(lv, size));
            float wg = Math.max(a.pw("💰 88888", size), a.pw(gold, size));
            float wt = Math.max(a.pw("🛡 8888/8888", size), a.pw(tank, size));
            int bg = Color.argb(110, 0, 0, 0);
            a.pill(c, left + wl / 2, cy, lv, size, Color.WHITE, 1, wl, bg);
            a.pill(c, left + wl + gap + wg / 2, cy, gold, size, Color.rgb(255, 213, 79), 1 + 0.08f * (float) Math.sin(goldPulse * Math.PI), wg, bg);
            boolean broken = g.tankHp <= 0, low = g.tankHp < g.tankMax() / 4;
            a.pill(c, left + wl + wg + gap * 2 + wt / 2, cy, tank, size, broken || low ? Color.rgb(255, 138, 128) : Color.rgb(178, 255, 89), 1, wt, bg);
            float ny = cy + size * 2.0f;
            if (baby) { drawBabyPill(c, h); ny += size * 2.0f; }
            if (broken) a.pill(c, left + a.pw("🔧 坦克冒烟了，去车库修理吧", size * 0.8f) / 2, ny, "🔧 坦克冒烟了，去车库修理吧", size * 0.8f, Color.WHITE, 1, 0, Color.argb(170, 198, 40, 40));
            // 地名：进新地方时大字弹出，然后收到右上角
            float lt = locT;
            if (lt < 2.6f) {
                float k = lt < 0.4f ? Art.easeOutBack(lt / 0.4f) : 1;
                float al = lt < 2.0f ? 1 : 1 - (lt - 2.0f) / 0.6f;
                a.text.setTextSize(h * 0.075f);
                c.save();
                c.scale(k, k, w / 2f, h * 0.28f);
                a.text.setColor(Color.argb((int) (140 * al), 0, 0, 0));
                c.drawText(locName, w / 2f + 4 * a.s, h * 0.28f + 4 * a.s, a.text);
                a.text.setColor(Color.argb((int) (255 * al), 255, 255, 255));
                c.drawText(locName, w / 2f, h * 0.28f, a.text);
                c.restore();
            }
            float pwn = a.pw("📍 " + locName, size);
            a.pill(c, w * 0.975f - pwn / 2, cy, "📍 " + locName, size, Color.WHITE, 1, 0, bg);
        }

        private void drawBabyPill(Canvas c, int h) {
            if (!baby) return;
            float size = h * 0.036f;
            String bs = "👶 宝宝模式";
            float wb = a.pw(bs, size);
            float y = mode == BATTLE ? h - size * 1.2f : h * 0.06f + size * 2.0f;
            float x = mode == BATTLE ? a.X(1010) - wb / 2 - size : getWidth() * 0.025f + wb / 2;
            if (mode == BATTLE) y = a.Y(18) + size;
            a.pill(c, x, y, bs, size, Color.rgb(255, 205, 210), 1, wb, Color.argb(110, 0, 0, 0));
        }

        // ------------------------------------------------------------ 对话框
        private void drawDialog(Canvas c, int w, int h) {
            if (lines.isEmpty()) return;
            float k = dialogClose >= 0 ? 1 - Art.easeInCubic(dialogClose / 0.22f) : Art.easeOutBack(uiT);
            float l = a.X(110), r = a.X(1490), t = a.Y(650), b = a.Y(870);
            c.save();
            c.translate(0, (1 - k) * 260 * a.s);
            a.panel(c, l, t, r, b, Color.argb(235, 33, 43, 54));
            String name = lineName(lineIdx);
            if (name.length() > 0) a.pill(c, l + a.pw(name, 34 * a.s) / 2 + 30 * a.s, t, name, 34 * a.s, Color.rgb(50, 40, 20), 1, 0, Color.rgb(255, 202, 40));
            String txt = lineText(lineIdx);
            String shown = txt.substring(0, Math.min(txt.length(), (int) chars));
            a.text.setTextAlign(Paint.Align.LEFT);
            a.text.setTextSize(48 * a.s);
            a.text.setColor(Color.WHITE);
            float maxW = r - l - 100 * a.s;
            if (a.text.measureText(txt) > maxW) {   // 长句子分两行（按整句宽度切，打字时不跳行）
                int cut = txt.length() / 2;
                c.drawText(shown.substring(0, Math.min(cut, shown.length())), l + 50 * a.s, t + 100 * a.s, a.text);
                if (shown.length() > cut) c.drawText(shown.substring(cut), l + 50 * a.s, t + 165 * a.s, a.text);
            } else c.drawText(shown, l + 50 * a.s, t + 125 * a.s, a.text);
            a.text.setTextAlign(Paint.Align.CENTER);
            if (chars >= txt.length()) {
                a.text.setTextSize(34 * a.s);
                a.text.setColor(Color.argb((int) (150 + 100 * Math.sin(time * 6)), 255, 213, 79));
                c.drawText(lineIdx + 1 < lines.size() ? "▼" : "OK", r - 50 * a.s, b - 26 * a.s + (float) Math.abs(Math.sin(time * 5)) * -6 * a.s, a.text);
            }
            c.restore();
        }

        private void drawToast(Canvas c, int w) {
            if (toastT > 2.6f || toast.length() == 0) return;
            float k = toastT < 0.35f ? Art.easeOutBack(toastT / 0.35f) : 1;
            float al = toastT < 2.1f ? 1 : 1 - (toastT - 2.1f) / 0.5f;
            float size = 34 * a.s;
            float y = a.Y(-40 + 190 * k);
            int bg = Color.argb((int) (200 * al), 33, 43, 54);
            a.pill(c, w / 2f, y, toast, size, Art.alpha(Color.WHITE, al), 1, 0, bg);
        }

        // ------------------------------------------------------------ 菜单
        private void drawMenu(Canvas c, int w, int h) {
            float k = Art.easeOutBack(uiT);
            boolean wide = menuType == M_GARAGE || menuType == M_PARTY;
            float rowH = 66;
            int n = menuRows.length;
            float mw = menuType == M_PARTY ? 1200 : wide ? 780 : menuType == M_FIELD ? 420 : 860;
            float mh = menuType == M_PARTY ? 700 : 150 + n * rowH + 40;
            float cx = menuType == M_GARAGE ? 450 : 800, cy = 450;
            if (menuType == M_FIELD) { cx = 1300; cy = 140 + mh / 2; }
            float l = cx - mw / 2, t = cy - mh / 2;
            c.save();
            c.scale(0.7f + 0.3f * k, 0.7f + 0.3f * k, a.X(cx), a.Y(cy));
            if (k < 1) c.translate(0, (1 - k) * 60 * a.s);
            a.panel(c, a.X(l), a.Y(t), a.X(l + mw), a.Y(t + mh), Color.argb(238, 33, 43, 54));
            a.text.setTextSize(48 * a.s);
            a.text.setColor(Color.rgb(255, 213, 79));
            c.drawText(menuTitle, a.X(cx), a.Y(t + 70), a.text);
            if (menuType == M_SHOP || menuType == M_GARAGE || menuType == M_INN) {
                String gs = "💰 " + Math.round(shownGold);
                float wg = Math.max(a.pw("💰 88888", 30 * a.s), a.pw(gs, 30 * a.s));
                a.pill(c, a.X(l + mw) - wg / 2 - 24 * a.s, a.Y(t + 56), gs, 30 * a.s, Color.rgb(255, 213, 79), 1 + 0.08f * (float) Math.sin(goldPulse * Math.PI), wg, Color.argb(120, 0, 0, 0));
            }
            if (menuType == M_PARTY) drawParty(c, l, t, mw);
            else {
                // 选中条缓动滑动
                float sy = t + 130 + menuSelY * rowH;
                a.paint.setColor(Color.argb(200, 255, 202, 40));
                a.rect.set(a.X(l + 24), a.Y(sy - 28), a.X(l + mw - 24), a.Y(sy + 28));
                c.drawRoundRect(a.rect, 18 * a.s, 18 * a.s, a.paint);
                a.text.setTextAlign(Paint.Align.LEFT);
                for (int i = 0; i < n; i++) {
                    float y = t + 130 + i * rowH;
                    boolean sel = i == menuSel;
                    float ps = sel ? 1 + 0.06f * (float) Math.sin(menuPulse * Math.PI) : 1;
                    a.text.setTextSize(34 * a.s * ps * (menuType == M_GARAGE ? 0.86f : 1));
                    a.text.setColor(sel ? Color.rgb(50, 40, 20) : menuOn[i] ? Color.WHITE : Color.argb(120, 255, 255, 255));
                    c.drawText(menuRows[i], a.X(l + 50), a.Y(y) + 12 * a.s, a.text);
                }
                a.text.setTextAlign(Paint.Align.CENTER);
                if (menuNote.length() > 0) {
                    a.text.setTextSize(30 * a.s);
                    a.text.setColor(Color.rgb(178, 255, 89));
                    c.drawText(menuNote, a.X(cx), a.Y(t + mh - 26), a.text);
                }
            }
            c.restore();
            if (menuType == M_GARAGE) drawGaragePreview(c, k);
        }

        /** 车库右边：坦克样子 + 三条能力条（缓动变长）。 */
        private void drawGaragePreview(Canvas c, float k) {
            float l = 870, t = 150, r = 1540, b = 760;
            c.save();
            c.translate((1 - k) * 300 * a.s, 0);
            a.panel(c, a.X(l), a.Y(t), a.X(r), a.Y(b), Color.argb(225, 38, 50, 56));
            c.save();
            c.translate(a.X((l + r) / 2 + 30), a.Y(t + 330));
            c.scale(a.s * 1.05f, a.s * 1.05f);
            a.tankSide(c, Math.round(shownCannon), Math.round(shownArmor), Math.round(shownEngine), 0, time, true, false);
            c.restore();
            a.text.setTextSize(34 * a.s);
            a.text.setColor(Color.WHITE);
            c.drawText("圆圆号 " + g.tankHp + "/" + g.tankMax(), a.X((l + r) / 2), a.Y(t + 380), a.text);
            String[] names = {"💥 主炮", "🛡 装甲", "⚙ 引擎"};
            float[] vals = {shownCannon, shownArmor, shownEngine};
            int[] cols = {Color.rgb(255, 112, 67), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245)};
            String[][] tier = {Data.CANNON_NAME, Data.ARMOR_NAME, Data.ENGINE_NAME};
            int[] lv = {g.cannon, g.armor, g.engine};
            for (int i = 0; i < 3; i++) {
                float y = t + 440 + i * 100;
                a.text.setTextAlign(Paint.Align.LEFT);
                a.text.setTextSize(30 * a.s);
                a.text.setColor(Color.WHITE);
                c.drawText(names[i] + "　" + tier[i][lv[i] - 1] + "（Lv" + lv[i] + "）", a.X(l + 40), a.Y(y), a.text);
                a.text.setTextAlign(Paint.Align.CENTER);
                a.bar(c, a.X(l + 40), a.Y(y + 18), (r - l - 80) * a.s, 24 * a.s, vals[i] / Data.MAX_LV, cols[i]);
            }
            c.restore();
        }

        private void drawParty(Canvas c, float l, float t, float mw) {
            float x0 = l + 60, y = t + 140;
            a.text.setTextAlign(Paint.Align.LEFT);
            a.text.setTextSize(36 * a.s);
            a.text.setColor(Color.WHITE);
            int need = g.expNext() - GameState.expFor(g.lv), have = g.exp - GameState.expFor(g.lv);
            c.drawText("队伍 Lv " + g.lv, a.X(x0), a.Y(y), a.text);
            a.text.setTextSize(28 * a.s);
            c.drawText("经验", a.X(x0 + 300), a.Y(y), a.text);
            a.bar(c, a.X(x0 + 380), a.Y(y - 22), 380 * a.s, 22 * a.s, need <= 0 ? 1 : have / (float) need, Color.rgb(179, 157, 219));
            int min = g.playSec / 60;
            c.drawText("⏱ " + (min / 60) + " 小时 " + (min % 60) + " 分　⭐ 悬赏 " + Math.min(5, g.bossesDone()) + "/5", a.X(x0 + 790), a.Y(y), a.text);
            y += 80;
            String[] who = {"小星", "小美", "豆豆"};
            boolean[] have3 = {true, g.has(GameState.F_FRIEND), g.has(GameState.F_DOG)};
            int[] hp = {g.heroHp, g.friendHp, g.dogHp}, max = {g.heroMax(), g.friendMax(), g.dogMax()}, atk = {g.heroAtk(), g.friendAtk(), g.dogAtk()};
            for (int i = 0; i < 3; i++) {
                a.text.setTextSize(32 * a.s);
                a.text.setColor(have3[i] ? Color.WHITE : Color.argb(110, 255, 255, 255));
                if (!have3[i]) { c.drawText(who[i] + "　还没遇到……", a.X(x0), a.Y(y), a.text); y += 70; continue; }
                c.drawText(who[i], a.X(x0), a.Y(y), a.text);
                a.bar(c, a.X(x0 + 120), a.Y(y - 24), 360 * a.s, 26 * a.s, hp[i] / (float) max[i], Color.rgb(255, 202, 40));
                c.drawText(hp[i] + "/" + max[i] + "　攻击 " + atk[i], a.X(x0 + 510), a.Y(y), a.text);
                y += 70;
            }
            y += 20;
            a.text.setTextSize(32 * a.s);
            a.text.setColor(Color.WHITE);
            c.drawText("🛡 圆圆号", a.X(x0), a.Y(y), a.text);
            a.bar(c, a.X(x0 + 180), a.Y(y - 24), 300 * a.s, 26 * a.s, g.tankHp / (float) g.tankMax(), Color.rgb(102, 187, 106));
            c.drawText(g.tankHp + "/" + g.tankMax() + "　炮弹 " + (baby ? "∞" : String.valueOf(g.shells)), a.X(x0 + 510), a.Y(y), a.text);
            y += 70;
            String[][] tier = {Data.CANNON_NAME, Data.ARMOR_NAME, Data.ENGINE_NAME};
            String[] nm = {"💥 主炮", "🛡 装甲", "⚙ 引擎"};
            float[] vals = {shownCannon, shownArmor, shownEngine};
            int[] lv = {g.cannon, g.armor, g.engine};
            for (int i = 0; i < 3; i++) {
                a.text.setTextSize(28 * a.s);
                c.drawText(nm[i] + " " + tier[i][lv[i] - 1], a.X(x0 + 40 + i * 360), a.Y(y), a.text);
                a.bar(c, a.X(x0 + 40 + i * 360), a.Y(y + 16), 300 * a.s, 20 * a.s, vals[i] / Data.MAX_LV, Color.rgb(66, 165, 245));
            }
            y += 90;
            StringBuilder items = new StringBuilder();
            for (int i = 0; i < 4; i++) items.append(Data.ITEM_ICON[i]).append(" ").append(Data.ITEM_NAME[i]).append(" ×").append(g.items[i]).append("　");
            c.drawText(items.toString(), a.X(x0), a.Y(y), a.text);
            a.text.setTextAlign(Paint.Align.CENTER);
        }

        // ------------------------------------------------------------ 转场遮罩
        private void drawTrans(Canvas c, int w, int h) {
            if (transT < 0) return;
            float half = transDur / 2;
            float t = transT < half ? Art.easeInCubic(transT / half) : 1 - Art.easeOutCubic((transT - half) / half);
            if (transFlash && transT < half * 0.6f) {   // 遇怪：先闪两下
                float f = (float) Math.abs(Math.sin(transT / (half * 0.6f) * Math.PI * 2));
                a.paint.setColor(Color.argb((int) (170 * f), 255, 255, 255));
                c.drawRect(0, 0, w, h, a.paint);
            }
            float maxR = (float) Math.hypot(w, h) / 2 + 10;
            float r = maxR * (1 - t);
            iris.reset();
            iris.setFillType(Path.FillType.EVEN_ODD);
            iris.addRect(0, 0, w, h, Path.Direction.CW);
            if (r > 1) iris.addCircle(w / 2f, h / 2f, r, Path.Direction.CW);
            a.paint.setColor(Color.rgb(20, 16, 28));
            c.drawPath(iris, a.paint);
        }

        // ------------------------------------------------------------ 标题 / 暂停 / 结局
        private void sceneBg(Canvas c, int w, int h, boolean night) {
            if (titleSkyH != h) {
                titleSky = new LinearGradient(0, 0, 0, a.Y(560), Color.rgb(129, 212, 250), Color.rgb(255, 236, 179), Shader.TileMode.CLAMP);
                titleSkyH = h;
            }
            a.paint.setColor(Color.WHITE);   // 先白色再上渐变
            a.paint.setShader(titleSky);
            c.drawRect(0, 0, w, a.Y(570), a.paint);
            a.paint.setShader(null);
            if (night) { a.paint.setColor(Color.argb(150, 40, 20, 90)); c.drawRect(0, 0, w, a.Y(570), a.paint); }
            a.paint.setColor(Color.rgb(174, 213, 129));
            a.path.reset();
            a.path.moveTo(0, a.Y(570));
            for (float x = 0; x <= W; x += 30) a.path.lineTo(a.X(x), a.Y(520 - 60 * (float) Math.abs(Math.sin(x / 300f))));
            a.path.lineTo(w, a.Y(570)); a.path.close();
            c.drawPath(a.path, a.paint);
            a.paint.setColor(Color.rgb(124, 179, 66));
            c.drawRect(0, a.Y(560), w, h, a.paint);
            a.paint.setColor(Color.WHITE);
            for (int i = 0; i < 4; i++) {
                float cx = ((i * 470 + time * (12 + i * 4)) % 2000) - 200, cy = 80 + i % 2 * 70;
                c.drawCircle(a.X(cx), a.Y(cy), 30 * a.s, a.paint);
                c.drawCircle(a.X(cx + 38), a.Y(cy - 14), 40 * a.s, a.paint);
                c.drawCircle(a.X(cx + 80), a.Y(cy), 30 * a.s, a.paint);
            }
        }

        private void drawTitle(Canvas c, int w, int h) {
            sceneBg(c, w, h, false);
            // 小坦克在草地上来回开，小怪物蹦蹦跳跳
            float tx = 800 + (float) Math.sin(time * 0.5f) * 420;
            c.save();
            c.translate(a.X(tx), a.Y(720));
            c.scale(a.s * 0.75f, a.s * 0.75f);
            a.tankSide(c, 3, 3, 3, 0, time * Math.signum((float) Math.cos(time * 0.5f)), true, false);
            c.restore();
            int[] kinds = {Data.K_GOO, Data.K_BUG, Data.K_WORM};
            int[] cols = {Data.M_COLOR[0], Data.M_COLOR[1], Data.M_COLOR[8]};
            for (int i = 0; i < 3; i++) {
                float mx = 180 + i * 600 + (i == 1 ? 220 : 0);
                float hop = Math.abs((float) Math.sin(time * 2.4f + i)) * 30;
                c.save();
                c.translate(a.X(mx), a.Y(830 - hop));
                c.scale(a.s * 0.6f, a.s * 0.6f);
                a.monster(c, kinds[i], cols[i], time + i);
                c.restore();
            }
            // 标题字：弹跳出现
            float k = Art.easeOutBounce(Math.min(1, time / 1.2f));
            a.text.setTextSize(150 * a.s);
            float ty = a.Y(-100 + 290 * k);
            a.text.setColor(Color.argb(120, 0, 0, 0));
            c.drawText("坦克大冒险", a.X(800) + 8 * a.s, ty + 8 * a.s, a.text);
            a.text.setColor(Color.rgb(255, 167, 38));
            c.drawText("坦克大冒险", a.X(800), ty, a.text);
            card(c, w, h);
        }

        private void card(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            float e = Art.easeOutBack(t);
            float cw = 900, ch = 330, cx = 800, cy = 520;
            c.save();
            c.translate(0, (1 - e) * 110 * a.s);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, a.X(cx), a.Y(cy));
            a.panel(c, a.X(cx - cw / 2), a.Y(cy - ch / 2), a.X(cx + cw / 2), a.Y(cy + ch / 2), Color.argb(232, 33, 43, 54));
            float y = cy - ch / 2;
            if (hasSave) {
                String[] opt = {"▶ 继续冒险", "重新开始"};
                for (int i = 0; i < 2; i++) {
                    float ox = cx - 200 + i * 400;
                    boolean sel = titleSel == i;
                    if (sel) {
                        a.paint.setColor(Color.argb(210, 255, 202, 40));
                        float pul = 1 + 0.03f * (float) Math.sin(time * 5);
                        a.rect.set(a.X(ox - 170 * pul), a.Y(y + 40), a.X(ox + 170 * pul), a.Y(y + 116));
                        c.drawRoundRect(a.rect, 30 * a.s, 30 * a.s, a.paint);
                    }
                    a.text.setTextSize(46 * a.s);
                    a.text.setColor(sel ? Color.rgb(50, 40, 20) : Color.WHITE);
                    c.drawText(opt[i], a.X(ox), a.Y(y + 94), a.text);
                }
                a.text.setTextSize(30 * a.s);
                a.text.setColor(Color.rgb(255, 213, 79));
                c.drawText(titleSel == 0 ? saveInfo : confirmNew ? "旧的存档会没掉哦！再按一次 OK 确定" : "从头开始新的冒险", a.X(cx), a.Y(y + 168), a.text);
            } else {
                a.text.setTextSize(40 * a.s);
                a.text.setColor(Color.rgb(255, 213, 79));
                c.drawText("开着小坦克，帮大家打倒捣蛋机器人！", a.X(cx), a.Y(y + 90), a.text);
                a.text.setTextSize(30 * a.s);
                a.text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText("方向键走路 · OK 说话和确认 · 返回 暂停", a.X(cx), a.Y(y + 150), a.text);
            }
            a.text.setTextSize(28 * a.s);
            a.text.setColor(Color.argb(210, 255, 255, 255));
            c.drawText((hasSave ? "◀ ▶ 选择　　" : "") + "▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), a.X(cx), a.Y(y + 222), a.text);
            a.text.setTextSize(42 * a.s);
            a.text.setColor(Color.WHITE);
            c.drawText(hasSave ? "按 OK 键出发" : "按 OK 键开始冒险", a.X(cx), a.Y(y + 292), a.text);
            c.restore();
            drawBabyTitle(c, h);
        }

        private void drawBabyTitle(Canvas c, int h) {
            if (!baby) return;
            float size = h * 0.036f;
            float wb = a.pw("👶 宝宝模式", size);
            a.pill(c, getWidth() * 0.025f + wb / 2, h * 0.06f, "👶 宝宝模式", size, Color.rgb(255, 205, 210), 1, wb, Color.argb(110, 0, 0, 0));
        }

        private void drawPause(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            a.paint.setColor(Color.argb((int) (120 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, a.paint);
            float e = Art.easeOutBack(t);
            float cw = 820, ch = 420, cx = 800, cy = 450;
            c.save();
            c.translate(0, (1 - e) * 110 * a.s);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, a.X(cx), a.Y(cy));
            a.panel(c, a.X(cx - cw / 2), a.Y(cy - ch / 2), a.X(cx + cw / 2), a.Y(cy + ch / 2), Color.argb(238, 33, 43, 54));
            float y = cy - ch / 2;
            a.text.setTextSize(80 * a.s);
            a.text.setColor(Color.rgb(255, 213, 79));
            c.drawText("休息一下", a.X(cx), a.Y(y + 110), a.text);
            a.text.setTextSize(34 * a.s);
            a.text.setColor(Color.rgb(178, 255, 89));
            c.drawText("已经自动存档啦", a.X(cx), a.Y(y + 175), a.text);
            a.text.setTextSize(30 * a.s);
            a.text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), a.X(cx), a.Y(y + 245), a.text);
            c.drawText("再按 返回 退出游戏", a.X(cx), a.Y(y + 295), a.text);
            a.text.setTextSize(44 * a.s);
            a.text.setColor(Color.WHITE);
            c.drawText("按 OK 键继续", a.X(cx), a.Y(y + 370), a.text);
            c.restore();
        }

        private void drawEnding(Canvas c, int w, int h) {
            sceneBg(c, w, h, true);
            // 满天星星烟花
            for (int i = 0; i < 6; i++) {
                float ft = (endT * 0.5f + i * 0.37f) % 1f;
                float fx = 200 + (i * 263) % 1200, fy = 140 + (i * 97) % 220;
                float r = 30 + 160 * Art.easeOutCubic(ft);
                for (int k = 0; k < 10; k++) {
                    double an = k * Math.PI / 5;
                    a.text.setTextSize(36 * a.s);
                    a.text.setColor(Color.argb((int) (255 * (1 - ft)), 255, 213 + (i * 7) % 40, 79 + (i * 40) % 170));
                    c.drawText("★", a.X(fx + (float) Math.cos(an) * r), a.Y(fy + (float) Math.sin(an) * r), a.text);
                }
            }
            float hop = Math.abs((float) Math.sin(endT * 4));
            c.save(); c.translate(a.X(560), a.Y(760)); c.scale(a.s * 0.8f, a.s * 0.8f); a.tankSide(c, g.cannon, g.armor, g.engine, 0, 0, true, false); c.restore();
            c.save(); c.translate(a.X(830), a.Y(780 - hop * 20)); c.scale(a.s * 1.3f, a.s * 1.3f); a.npc(c, MapData.L_MEI, endT); c.restore();
            c.save(); c.translate(a.X(960), a.Y(790)); c.scale(a.s * 1.2f, a.s * 1.2f); a.dog(c, endT, true); c.restore();
            c.save(); c.translate(a.X(1110), a.Y(780)); c.scale(a.s * 1.3f, a.s * 1.3f); a.npc(c, MapData.L_DOCTOR, endT); c.restore();
            c.save(); c.translate(a.X(1300), a.Y(790 - hop * 14)); c.scale(a.s * 0.55f, a.s * 0.55f); a.monster(c, Data.K_GIANT, Data.M_COLOR[Data.FINAL], endT); c.restore();
            if (endCard) {
                float t = Math.max(0, cardT);
                float e = Art.easeOutBack(t);
                float cw = 900, ch = 380, cx = 800, cy = 330;
                c.save();
                c.translate(0, (1 - e) * 110 * a.s);
                c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, a.X(cx), a.Y(cy));
                a.panel(c, a.X(cx - cw / 2), a.Y(cy - ch / 2), a.X(cx + cw / 2), a.Y(cy + ch / 2), Color.argb(232, 33, 43, 54));
                float y = cy - ch / 2;
                a.text.setTextSize(84 * a.s);
                a.text.setColor(Color.rgb(255, 213, 79));
                c.drawText("大冒险完成！", a.X(cx), a.Y(y + 110), a.text);
                a.text.setTextSize(34 * a.s);
                a.text.setColor(Color.WHITE);
                int min = g.playSec / 60, opened = Integer.bitCount(g.chests);
                c.drawText("队伍 Lv " + g.lv + " · 用时 " + (min / 60) + " 小时 " + (min % 60) + " 分 · 宝箱 " + opened + "/" + MapData.CHESTS.length, a.X(cx), a.Y(y + 185), a.text);
                c.drawText("谢谢你帮大家交到了新朋友！", a.X(cx), a.Y(y + 245), a.text);
                a.text.setTextSize(42 * a.s);
                c.drawText("按 OK 键回到标题", a.X(cx), a.Y(y + 325), a.text);
                c.restore();
            }
        }
    }
}
