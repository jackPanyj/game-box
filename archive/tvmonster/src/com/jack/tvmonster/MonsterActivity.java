package com.jack.tvmonster;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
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
 * 小怪物伙伴：在小镇和三片野外走一走，草丛里会遇到野生小怪物。回合制比一比，喂果果交朋友（不用抓），
 * 队伍最多 4 只，一起升级、长大。打赢 3 位徽章挑战者，再去节日广场挑战彩虹队长。
 * 方向键走路 / 选择，OK 确认、说话；返回打开暂停卡片，卡片上再按返回退出（自动保存）。
 * 宝宝模式（KidCare.baby()）：一颗果果就能交到朋友，伙伴不会累倒（休息两回合就回来），没人按键时自动比赛。
 */
public class MonsterActivity extends Activity {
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
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        static final float TS = 100;   // 一格 100 虚拟像素，屏幕上能看到 16×9 格
        static final int M_TITLE = 0, M_WORLD = 1, M_BATTLE = 2, M_TEAM = 3, M_BOOK = 4, M_STARTER = 5, M_EVOLVE = 6;
        static final int C_NONE = 0, C_TITLE = 1, C_PAUSE = 2, C_CONFIRM = 3, C_CHAMP = 4, C_BPAUSE = 5;
        static final int A_NONE = 0, A_STARTER = 1, A_TRAINER = 2, A_CHAMP = 3;
        static final int T_BATTLE = 1, T_WARP = 2, T_BACK = 3, T_LOSE = 4, T_NEW = 5, T_CONTINUE = 6;
        static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};

        final MonUi ui = new MonUi();
        final Toon hero = new Toon(), cardHero = new Toon();
        final java.util.HashMap<World.Npc, Toon> npcToons = new java.util.HashMap<>();
        float focus0 = 1, focus1, focus2;
        final Random random = new Random();
        final SharedPreferences prefs;
        final boolean baby = KidCare.baby();
        Sfx sfx = new Sfx();
        Music music = new Music();
        final Scenes scenes;
        final BattleScene battle;
        boolean soundOn, musicOn, hidden, frameScheduled;
        long lastFrame;
        float time;

        Save g;                      // 当前冒险；标题画面上为 null 或者是读出来的存档
        Save saved;                  // 读到的存档（有就能“继续”）
        int mode = M_TITLE, card = C_TITLE, cardSel;
        float cardT, modeT;

        // 对话
        final ArrayList<String[]> dlg = new ArrayList<>();
        float dlgT, dlgOpen;
        int dlgAction, dlgArg;

        // 转场：前半段盖住，执行动作，后半段打开
        float transT = -1;
        int transKind, transAction, transArg;
        boolean transMid;

        // 地图
        int tx, ty, dir;
        float px, py, walk;
        int fx, fy;
        float fpx, fpy;
        boolean follower, pendingArrive;
        int heldDir = -1, steps;
        float bumpT = 9, idleT;

        // 进化、比赛之后要做的事
        final ArrayList<Integer> evoQueue = new ArrayList<>();
        int afterTrainer = -1;

        // 粒子（亮晶晶、彩带、爱心）
        static final class Bit { float x, y, vx, vy, life, max, size; int color, kind; }
        final ArrayList<Bit> bits = new ArrayList<>();
        final ArrayList<Bit> pool = new ArrayList<>();

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("monster", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            saved = Save.decode(prefs.getString(baby ? "save_baby" : "save", null));
            hero.shirt = 0xFFE53935; hero.hat = Toon.HAT_CAP; hero.hatColor = 0xFFD32F2F; hero.pants = 0xFF3F51B5; hero.rebuild();
            cardHero.shirt = 0xFFE53935; cardHero.hat = Toon.HAT_CAP; cardHero.hatColor = 0xFFD32F2F; cardHero.pants = 0xFF3F51B5; cardHero.rebuild();
            scenes = new Scenes(this);
            battle = new BattleScene(this);
            setFocusable(true);
            playMusic(Music.TOWN);
        }

        // ------------------------------------------------------------ 存档、声音

        void save() {
            if (g == null) return;
            g.x = tx; g.y = ty; g.dir = dir;
            String s = g.encode();
            prefs.edit().putString(baby ? "save_baby" : "save", s).apply();
            saved = g;
        }

        void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        void playMusic(int id) { if (music != null && musicOn) music.play(id); }

        int areaMusic() {
            if (g == null) return Music.TOWN;
            return g.map == World.TOWN || g.map == World.FESTIVAL ? Music.TOWN : Music.ROUTE;
        }

        void toggleMusic() {
            musicOn = !musicOn;
            prefs.edit().putBoolean("music", musicOn).apply();
            if (music != null) { if (musicOn) music.play(mode == M_BATTLE ? Music.BATTLE : areaMusic()); else music.pause(); }
            sound(Sfx.MOVE);
        }

        void toggleSound() {
            soundOn = !soundOn;
            prefs.edit().putBoolean("sound", soundOn).apply();
            sound(Sfx.MOVE);
        }

        void onLeave() {
            hidden = true;
            if (g != null && mode != M_TITLE) save();
            if (mode == M_BATTLE && card == C_NONE) { card = C_BPAUSE; cardT = 0; }
            else if ((mode == M_WORLD) && card == C_NONE && dlg.isEmpty() && transT < 0) { card = C_PAUSE; cardT = 0; cardSel = 0; }
            heldDir = -1;
            if (music != null) music.pause();
        }

        void onReturn() {
            hidden = false; lastFrame = 0;
            if (music != null && musicOn) music.resume();
            kick();
        }

        // ------------------------------------------------------------ 流程

        void newGame() {
            g = new Save();
            enterMap(World.START_MAP, World.START_X, World.START_Y, World.START_DIR);
            mode = M_WORLD; card = C_NONE;
            say(A_STARTER, 0,
                    "大树爷爷", "欢迎来到暖阳镇！我是这里的大树爷爷。",
                    "大树爷爷", "小怪物们都在等着交新朋友呢。",
                    "大树爷爷", "先选一个小伙伴，陪你一起去冒险吧！");
        }

        void continueGame() {
            g = saved;
            enterMap(g.map, g.x, g.y, g.dir);
            mode = M_WORLD; card = C_NONE;
            playMusic(areaMusic());
        }

        void enterMap(int map, int x, int y, int d) {
            g.map = map;
            tx = x; ty = y; dir = d;
            px = x; py = y;
            fx = x - DX[d]; fy = y - DY[d];
            if (!World.walkable(map, fx, fy, g.badges)) { fx = x; fy = y; }
            fpx = fx; fpy = fy;
            follower = g.teamSize() > 0;
            pendingArrive = false;
            steps = 0;
        }

        void chooseStarter(int sp) {
            Mon m = new Mon(sp, 5);
            g.add(m);
            g.berries = 5;
            follower = true;
            fx = tx; fy = ty + 1; fpx = fx; fpy = fy;
            mode = M_WORLD;
            sound(Sfx.FRIEND);
            save();
            say(A_NONE, 0,
                    "大树爷爷", m.name() + " 成为了你的伙伴！",
                    "大树爷爷", "东边的花草小径有很多高草丛，走进去就能遇到小怪物。",
                    "大树爷爷", "喂它们吃果果 🍓，就能交到新朋友。累了就回来，大树会让大家精神满满！",
                    "大树爷爷", "集齐 3 枚徽章，就能参加北边的节日大会哦。出发吧！");
            playMusic(Music.TOWN);
        }

        /** 说几句话：参数是 名字, 内容, 名字, 内容…… 说完执行 action。 */
        void say(int action, int arg, String... pairs) {
            dlg.clear();
            for (int i = 0; i + 1 < pairs.length; i += 2) dlg.add(new String[]{pairs[i], pairs[i + 1]});
            dlgAction = action; dlgArg = arg;
            dlgT = 0; dlgOpen = 0;
            heldDir = -1;
            sound(Sfx.TALK);
        }

        private void dialogNext() {
            if (dlgT < 0.25f) return;
            dlg.remove(0);
            dlgT = 0;
            if (!dlg.isEmpty()) { sound(Sfx.TALK); return; }
            int a = dlgAction;
            dlgAction = A_NONE;
            switch (a) {
                case A_STARTER: mode = M_STARTER; modeT = 0; scenes.starterSel = 0; break;
                case A_TRAINER: startTrainer(dlgArg); break;
                case A_CHAMP: card = C_CHAMP; cardT = 0; confetti(); sound(Sfx.BADGE); playMusic(Music.WIN); break;
            }
        }

        void transition(int action, int arg, int kind) {
            transT = 0; transAction = action; transArg = arg; transKind = kind; transMid = false;
            heldDir = -1;
        }

        private void transitionMid() {
            switch (transAction) {
                case T_BATTLE: mode = M_BATTLE; battle.begin(); break;
                case T_WARP: {
                    int[] wp = World.WARPS[transArg];
                    int oldMusic = areaMusic();
                    enterMap(wp[3], wp[4], wp[5], wp[6]);
                    if (areaMusic() != oldMusic) playMusic(areaMusic());
                    save();
                    break;
                }
                case T_BACK: mode = M_WORLD; playMusic(areaMusic()); afterBattle(); break;
                case T_LOSE:
                    mode = M_WORLD;
                    g.healAll();
                    enterMap(World.TREE_MAP, World.TREE_X, World.TREE_Y + 1, 0);
                    playMusic(Music.TOWN);
                    healSparkles();
                    save();
                    say(A_NONE, 0, "大树爷爷", "差一点点！大家在大树下休息好啦。", "大树爷爷", "多交几个朋友、多练一练，下次一定行！");
                    break;
                case T_NEW: newGame(); playMusic(Music.TOWN); break;
                case T_CONTINUE: continueGame(); break;
            }
        }

        // ------------------------------------------------------------ 比赛

        void startWild() {
            int map = g.map;
            if (World.WILD_SP[map].length == 0) return;
            int lv = World.WILD_MIN[map] + random.nextInt(World.WILD_MAX[map] - World.WILD_MIN[map] + 1);
            if (baby) lv = Math.max(2, lv - 1);
            Mon m = new Mon(World.pickWild(map, random), lv);
            g.see(m.sp);
            battle.setup(new Mon[]{m}, true, -1);
            sound(Sfx.ENCOUNTER);
            transition(T_BATTLE, 0, 1);
        }

        void startTrainer(int t) {
            int[] sp = World.TRAINER_TEAM[t], lv = World.TRAINER_LV[t];
            Mon[] foes = new Mon[sp.length];
            int bonus = t == 3 ? Math.min(12, g.champ * 3) : 0;   // 冠军再比一场，会更强一点
            for (int i = 0; i < sp.length; i++) { foes[i] = new Mon(sp[i], lv[i] + bonus); if (baby) foes[i] = new Mon(sp[i], Math.max(2, lv[i] + bonus - 2)); }
            for (Mon m : foes) g.see(m.sp);
            battle.setup(foes, false, t);
            sound(Sfx.ENCOUNTER);
            transition(T_BATTLE, 0, 1);
        }

        /** BattleScene 演完了。 */
        void battleDone(int result, int trainer, Mon friend) {
            for (int i = 0; i < Save.TEAM; i++) if (g.team[i] != null && g.team[i].canEvolve()) evoQueue.add(i);
            afterTrainer = -1;
            if (result == Battle.LOSE) { evoQueue.clear(); transition(T_LOSE, 0, 0); return; }
            if (result == Battle.FRIEND && friend != null) {
                friend.clearBattle();
                int where = g.add(friend);
                if (where == 1) afterFriendMsg = friend.name() + " 住进了朋友之家，在伙伴页面可以换它上场。";
                else if (where < 0) afterFriendMsg = "朋友之家住满啦，" + friend.name() + " 记进了图鉴。";
                else afterFriendMsg = null;
            } else afterFriendMsg = null;
            if (result == Battle.WIN && trainer >= 0) afterTrainer = trainer;
            for (Mon m : g.team) if (m != null) {
                int hp = m.hp;
                m.clearBattle();
                // 宝宝模式：休息中的伙伴比赛完就回来了
                m.hp = baby && hp <= 0 ? Math.max(1, m.maxHp() / 2) : hp;
            }
            transition(T_BACK, 0, 0);
        }

        String afterFriendMsg;

        /** 回到地图以后：先进化，再说比赛结果。 */
        void afterBattle() {
            if (!evoQueue.isEmpty()) {
                int i = evoQueue.remove(0);
                Mon m = g.team[i];
                if (m != null && m.canEvolve()) { scenes.startEvolve(m); mode = M_EVOLVE; modeT = 0; return; }
                afterBattle();
                return;
            }
            save();
            if (afterFriendMsg != null) { String s = afterFriendMsg; afterFriendMsg = null; say(A_NONE, 0, "", s); return; }
            if (afterTrainer >= 0) {
                int t = afterTrainer;
                afterTrainer = -1;
                World.Npc n = trainerNpc(t);
                String name = n == null ? "" : n.name;
                if (t < 3) {
                    if (g.badges <= t) g.badges = t + 1;
                    save();
                    sound(Sfx.BADGE);
                    say(A_NONE, 0, name, World.TRAINER_WIN[t],
                            "", "得到了 " + World.TRAINER_ICON[t] + " " + World.TRAINER_BADGE[t] + "！",
                            name, World.TRAINER_AGAIN[t]);
                } else {
                    g.champ++;
                    save();
                    say(A_CHAMP, 0, name, World.TRAINER_WIN[3]);
                }
            }
        }

        World.Npc trainerNpc(int t) {
            for (World.Npc n : World.NPCS) if (n.kind == World.NPC_TRAINER && n.trainer == t) return n;
            return null;
        }

        boolean trainerBeaten(int t) { return t < 3 ? g.badges > t : g.champ > 0; }

        // ------------------------------------------------------------ 输入

        static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        static int dirOf(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: return 0;
                case KeyEvent.KEYCODE_DPAD_RIGHT: return 1;
                case KeyEvent.KEYCODE_DPAD_DOWN: return 2;
                case KeyEvent.KEYCODE_DPAD_LEFT: return 3;
            }
            return -1;
        }

        boolean back() {
            idleT = 0;
            if (transT >= 0) return false;
            if (card == C_PAUSE || card == C_BPAUSE) { save(); return true; }
            if (card == C_CONFIRM) { card = C_TITLE; cardT = 0; sound(Sfx.BACK); return false; }
            if (card == C_CHAMP) { card = C_NONE; playMusic(areaMusic()); return false; }
            if (mode == M_TITLE) return true;
            if (mode == M_STARTER || mode == M_EVOLVE) { card = C_BPAUSE; cardT = 0; sound(Sfx.BACK); return false; }
            if (mode == M_TEAM || mode == M_BOOK) { scenes.close(); return false; }
            if (mode == M_BATTLE) {
                if (battle.back()) return false;
                card = C_BPAUSE; cardT = 0; sound(Sfx.BACK);
                return false;
            }
            // 地图上（对话中也可以）：打开暂停卡片
            card = C_PAUSE; cardT = 0; cardSel = 0; heldDir = -1;
            sound(Sfx.BACK);
            return false;
        }

        void keyUp(int k) {
            int d = dirOf(k);
            if (d >= 0 && d == heldDir) heldDir = -1;
        }

        boolean keyDown(int k, int repeat) {
            idleT = 0;
            if (transT >= 0) return true;
            int d = dirOf(k);
            if (card != C_NONE) { if (repeat == 0) cardKey(k, d); return true; }
            switch (mode) {
                case M_BATTLE: return battle.key(k, d, repeat);
                case M_TEAM: case M_BOOK: case M_STARTER: case M_EVOLVE: return scenes.key(k, d, repeat);
                case M_WORLD:
                    if (!dlg.isEmpty()) { if (repeat == 0 && isOk(k)) dialogNext(); return true; }
                    if (d >= 0) {
                        if (repeat == 0) { heldDir = d; tryStep(d, true); }
                        else heldDir = d;
                        return true;
                    }
                    if (isOk(k)) { if (repeat == 0) interact(); return true; }
                    return false;
            }
            return false;
        }

        private void cardKey(int k, int d) {
            if (cardT < 0.25f) return;
            if (d == 0) { toggleMusic(); return; }
            if (d == 2) { toggleSound(); return; }
            switch (card) {
                case C_TITLE: {
                    int n = saved != null ? 2 : 1;
                    if (d == 1 || d == 3) { cardSel = (cardSel + (d == 1 ? 1 : n - 1)) % n; sound(Sfx.MOVE); return; }
                    if (!isOk(k)) return;
                    sound(Sfx.OK);
                    if (saved != null && cardSel == 0) { transition(T_CONTINUE, 0, 0); }
                    else if (saved != null) { card = C_CONFIRM; cardT = 0; }
                    else transition(T_NEW, 0, 0);
                    return;
                }
                case C_CONFIRM:
                    if (isOk(k)) { sound(Sfx.OK); saved = null; transition(T_NEW, 0, 0); }
                    return;
                case C_PAUSE:
                    if (d == 1 || d == 3) { cardSel = (cardSel + (d == 1 ? 1 : 2)) % 3; sound(Sfx.MOVE); return; }
                    if (!isOk(k)) return;
                    sound(Sfx.OK);
                    card = C_NONE;
                    if (cardSel == 1) scenes.openTeam(false);
                    else if (cardSel == 2) scenes.openBook();
                    if (musicOn && music != null) music.resume();
                    return;
                case C_BPAUSE:
                    if (isOk(k)) { card = C_NONE; sound(Sfx.OK); if (musicOn && music != null) music.resume(); }
                    return;
                case C_CHAMP:
                    if (isOk(k)) { card = C_NONE; sound(Sfx.OK); playMusic(areaMusic()); }
                    return;
            }
        }

        // ------------------------------------------------------------ 地图：走路、说话

        private boolean close() { return Math.abs(px - tx) + Math.abs(py - ty) < 0.3f; }

        private void tryStep(int d, boolean pressed) {
            if (!close() || pendingArrive) return;
            dir = d;
            int nx = tx + DX[d], ny = ty + DY[d];
            if (World.walkable(g.map, nx, ny, g.badges) && World.npcAt(g.map, nx, ny) == null) {
                fx = tx; fy = ty;
                tx = nx; ty = ny;
                steps++;
                pendingArrive = true;
                return;
            }
            if (pressed || bumpT > 0.45f) {
                bumpT = 0;
                sound(Sfx.BUMP);
                char t = World.tile(g.map, nx, ny);
                if (t >= '1' && t <= '3' && pressed) {
                    int need = t - '0';
                    say(A_NONE, 0, "", "栅栏上写着：要有 " + need + " 枚徽章才能过去哦！（现在有 " + g.badges + " 枚）");
                }
            }
        }

        private void arrive() {
            pendingArrive = false;
            for (int i = 0; i < World.WARPS.length; i++) {
                int[] wp = World.WARPS[i];
                if (wp[0] == g.map && wp[1] == tx && wp[2] == ty) { sound(Sfx.WARP); transition(T_WARP, i, 0); return; }
            }
            if (World.tile(g.map, tx, ty) == ',' && steps >= 3 && anyReady()) {
                float chance = baby ? 0.1f : 0.13f;
                if (random.nextFloat() < chance) { steps = 0; startWild(); }
            }
        }

        private boolean anyReady() {
            for (Mon m : g.team) if (m != null && m.hp > 0) return true;
            return false;
        }

        private void interact() {
            int nx = tx + DX[dir], ny = ty + DY[dir];
            if (!close()) return;
            World.Npc n = World.npcAt(g.map, nx, ny);
            if (n != null) {
                if (n.kind == World.NPC_TRAINER) {
                    int t = n.trainer;
                    if (g.teamSize() == 0) return;
                    if (trainerBeaten(t) && t < 3) { say(A_NONE, 0, n.name, World.TRAINER_AGAIN[t]); return; }
                    if (t == 3 && g.champ > 0) { say(A_TRAINER, t, n.name, World.TRAINER_AGAIN[3], n.name, "那就开始吧！"); return; }
                    say(A_TRAINER, t, n.name, World.TRAINER_HELLO[t]);
                    return;
                }
                String[] pairs = new String[n.lines.length * 2];
                for (int i = 0; i < n.lines.length; i++) { pairs[i * 2] = n.name; pairs[i * 2 + 1] = n.lines[i]; }
                say(A_NONE, 0, pairs);
                return;
            }
            char t = World.tile(g.map, nx, ny);
            if (t == 'Y') {
                g.healAll();
                int add = Math.max(0, Save.BERRY_MAX - g.berries);
                g.berries = Math.max(g.berries, Save.BERRY_MAX);
                save();
                healSparkles();
                sound(Sfx.HEAL);
                if (add > 0) say(A_NONE, 0, "大树爷爷", "大树轻轻摇了摇叶子……大家都精神满满啦！", "大树爷爷", "树上掉下了 " + add + " 颗果果 🍓，收好哦！");
                else say(A_NONE, 0, "大树爷爷", "大树轻轻摇了摇叶子……大家都精神满满啦！");
            } else if (t == 'P') {
                say(A_NONE, 0, "", "这是节日舞台，彩旗在风里飘呀飘。");
            } else if (t == 'H') {
                say(A_NONE, 0, "", "门关着，里面传来好闻的饭香。");
            } else if (t == '~') {
                say(A_NONE, 0, "", "水里有小鱼游来游去。");
            }
        }

        // ------------------------------------------------------------ 粒子

        Bit bit() {
            Bit b = pool.isEmpty() ? new Bit() : pool.remove(pool.size() - 1);
            bits.add(b);
            return b;
        }

        void healSparkles() {
            float cx = World.TREE_X * TS + 50, cy = World.TREE_Y * TS - 60;
            for (int i = 0; i < 26 && bits.size() < 220; i++) {
                Bit b = bit();
                b.x = cx + (random.nextFloat() - 0.5f) * 260; b.y = cy + (random.nextFloat() - 0.5f) * 160;
                b.vx = (random.nextFloat() - 0.5f) * 40; b.vy = -40 - random.nextFloat() * 60;
                b.max = b.life = 1.0f + random.nextFloat() * 0.8f; b.size = 18 + random.nextFloat() * 12;
                b.color = i % 2 == 0 ? 0xFFFFF59D : 0xFFF8BBD0; b.kind = 1;   // 地图坐标里的亮晶晶
            }
        }

        void confetti() {
            int[] cols = {0xFFFF8A80, 0xFFFFD54F, 0xFF81C784, 0xFF64B5F6, 0xFFBA68C8};
            for (int i = 0; i < 90 && bits.size() < 220; i++) {
                Bit b = bit();
                b.x = random.nextFloat() * MonUi.W; b.y = -40 - random.nextFloat() * 300;
                b.vx = (random.nextFloat() - 0.5f) * 120; b.vy = 120 + random.nextFloat() * 160;
                b.max = b.life = 3f + random.nextFloat() * 2; b.size = 10 + random.nextFloat() * 10;
                b.color = cols[i % cols.length]; b.kind = 2;   // 屏幕坐标里的彩带
            }
        }

        // ------------------------------------------------------------ 循环

        void kick() {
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
            cardT = Math.min(1, cardT + dt / 0.38f);
            modeT += dt;
            bumpT += dt;
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt;
                if (b.kind == 2) b.vx += (float) Math.sin(time * 3 + i) * 30 * dt;
                if (b.life <= 0) { bits.remove(i); pool.add(b); }
            }
            if (transT >= 0) {
                float dur = transKind == 1 ? 0.55f : 0.35f;
                transT += dt;
                if (!transMid && transT >= dur) { transMid = true; transitionMid(); }
                if (transT >= dur * 2) transT = -1;
            }
            if (!dlg.isEmpty()) { dlgT += dt; dlgOpen = Math.min(1, dlgOpen + dt / 0.3f); }
            focus0 = Ui.approach(focus0, cardSel == 0 ? 1 : 0, 14, dt);
            focus1 = Ui.approach(focus1, cardSel == 1 ? 1 : 0, 14, dt);
            focus2 = Ui.approach(focus2, cardSel == 2 ? 1 : 0, 14, dt);
            cardHero.pose = card == C_CHAMP ? Toon.HAPPY : card == C_PAUSE || card == C_BPAUSE ? Toon.SIT : card == C_CONFIRM ? Toon.THINK : Toon.WAVE;
            cardHero.update(dt);
            if (card != C_NONE) return;   // 暂停卡片：一切停住
            switch (mode) {
                case M_BATTLE: battle.update(dt); break;
                case M_TEAM: case M_BOOK: case M_STARTER: case M_EVOLVE: scenes.update(dt); break;
                case M_WORLD: updateWorld(dt); break;
            }
        }

        private void updateWorld(float dt) {
            if (g == null) return;
            if (dlg.isEmpty() && transT < 0 && heldDir >= 0) tryStep(heldDir, false);
            float k = Math.min(1, dt * 6.5f);
            float ox = px, oy = py;
            px += (tx - px) * k; py += (ty - py) * k;
            if (Math.abs(tx - px) < 0.002f) px = tx;
            if (Math.abs(ty - py) < 0.002f) py = ty;
            float moved = Math.abs(px - ox) + Math.abs(py - oy);
            walk += moved * 3.2f;
            fpx += (fx - fpx) * k; fpy += (fy - fpy) * k;
            hero.pose = moved > 0.002f ? Toon.WALK : Toon.IDLE;
            hero.update(dt);
            for (World.Npc n : World.NPCS) {
                if (n.map != g.map) continue;
                Toon nt = npcToon(n);
                boolean talking = !dlg.isEmpty() && Math.abs(n.x - tx) + Math.abs(n.y - ty) == 1;
                boolean beaten = n.kind == World.NPC_TRAINER && trainerBeaten(n.trainer);
                nt.pose = talking ? Toon.WAVE : beaten ? Toon.HAPPY : Toon.IDLE;
                nt.update(dt);
            }
            if (pendingArrive && Math.abs(px - tx) + Math.abs(py - ty) < 0.12f) arrive();
        }

        // ------------------------------------------------------------ 绘制

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            ui.layout(w, h);
            switch (mode) {
                case M_TITLE: scenes.drawTitleBg(c, w, h); break;
                case M_WORLD: drawWorld(c, w, h); break;
                case M_BATTLE: battle.draw(c, w, h); break;
                default: scenes.draw(c, w, h); break;
            }
            for (Bit b : bits) if (b.kind == 2) {   // 彩带在最上层
                ui.paint.setColor(MonUi.alpha(b.color, Math.min(1, b.life / b.max * 2)));
                c.save();
                c.rotate(b.life * 200, ui.X(b.x), ui.Y(b.y));
                ui.rect.set(ui.X(b.x - b.size / 2), ui.Y(b.y - b.size / 4), ui.X(b.x + b.size / 2), ui.Y(b.y + b.size / 4));
                c.drawRect(ui.rect, ui.paint);
                c.restore();
            }
            if (card != C_NONE && cardT > 0) drawCard(c, w, h);
            if (transT >= 0) drawTransition(c, w, h);
        }

        float camX, camY;

        private void drawWorld(Canvas c, int w, int h) {
            int map = g.map, mw = World.w(map), mh = World.h(map);
            camX = Math.max(0, Math.min(mw * TS - MonUi.W, px * TS + 50 - MonUi.W / 2));
            camY = Math.max(0, Math.min(mh * TS - MonUi.H, py * TS + 50 - MonUi.H / 2));
            Paint p = ui.paint;
            p.setColor(groundColor(map));
            c.drawRect(0, 0, w, h, p);
            int x0 = (int) Math.floor(camX / TS) - 1, y0 = (int) Math.floor(camY / TS) - 1;
            int x1 = x0 + 18, y1 = y0 + 12;
            for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) drawGround(c, map, x, y);
            for (int y = y0; y <= y1 + 1; y++) {
                for (int x = x0; x <= x1; x++) drawObject(c, map, x, y);
                for (World.Npc n : World.NPCS) if (n.map == map && n.y == y) drawNpc(c, n);
                if (follower && Math.round(fpy) == y && g.team[0] != null) drawFollower(c);
                if (Math.round(py) == y) drawPlayer(c);
            }
            for (Bit b : bits) if (b.kind == 1) {
                float a = Math.min(1, b.life / b.max * 2);
                ui.txt(c, "✦", wx(b.x), wy(b.y), b.size, MonUi.alpha(b.color, a), 0);
            }
            drawWorldHud(c);
            if (!dlg.isEmpty()) drawDialog(c);
        }

        float wx(float x) { return x - camX; }
        float wy(float y) { return y - camY; }

        static int groundColor(int map) {
            switch (map) {
                case World.MEADOW: return 0xFFAED581;
                case World.LAKE: return 0xFF9CCC65;
                case World.VALLEY: return 0xFFD7C29E;
                case World.FESTIVAL: return 0xFFC5E1A5;
                default: return 0xFFA5D46A;
            }
        }

        private static int hash(int x, int y, int m) { int hsh = x * 73856093 ^ y * 19349663 ^ m * 83492791; return hsh & 0x7fffffff; }

        private void drawGround(Canvas c, int map, int x, int y) {
            char t = World.tile(map, x, y);
            float l = wx(x * TS), tp = wy(y * TS);
            Paint p = ui.paint;
            int hs = hash(x, y, map);
            switch (t) {
                case '=': case 'w': case '1': case '2': case '3':
                    p.setColor(map == World.VALLEY ? 0xFFC8B08A : 0xFFE6D3A3);
                    ui.rect.set(ui.X(l - 2), ui.Y(tp - 2), ui.X(l + TS + 2), ui.Y(tp + TS + 2));
                    c.drawRect(ui.rect, p);
                    p.setColor(0x22000000);
                    c.drawCircle(ui.X(l + 20 + hs % 60), ui.Y(tp + 30 + (hs >> 4) % 40), 5 * ui.s, p);
                    break;
                case ',': {
                    p.setColor(map == World.VALLEY ? 0xFFB5A27A : 0xFF7CB342);
                    ui.rect.set(ui.X(l), ui.Y(tp), ui.X(l + TS), ui.Y(tp + TS));
                    c.drawRect(ui.rect, p);
                    grass(c, l, tp, x, y, map, false);
                    break;
                }
                case '~': {
                    p.setColor(0xFF4FC3F7);
                    ui.rect.set(ui.X(l - 1), ui.Y(tp - 1), ui.X(l + TS + 1), ui.Y(tp + TS + 1));
                    c.drawRect(ui.rect, p);
                    p.setColor(0x88E1F5FE);
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4 * ui.s);
                    float wv = (float) Math.sin(time * 2 + x * 1.3f + y) * 10;
                    ui.rect.set(ui.X(l + 15 + wv), ui.Y(tp + 30), ui.X(l + 55 + wv), ui.Y(tp + 50));
                    c.drawArc(ui.rect, 200, 140, false, p);
                    ui.rect.set(ui.X(l + 45 - wv), ui.Y(tp + 64), ui.X(l + 85 - wv), ui.Y(tp + 84));
                    c.drawArc(ui.rect, 200, 140, false, p);
                    p.setStyle(Paint.Style.FILL);
                    break;
                }
                case 'f': {
                    int[] cols = {0xFFFFF59D, 0xFFFFFFFF, 0xFFF8BBD0, 0xFFFFAB91};
                    for (int i = 0; i < 3; i++) {
                        float cx = l + 22 + (hs >> (i * 3)) % 56, cy = tp + 22 + (hs >> (i * 4 + 2)) % 56;
                        p.setColor(cols[(hs + i) % 4]);
                        for (int q = 0; q < 5; q++) {
                            double a = q * Math.PI * 2 / 5 + time * 0.3;
                            c.drawCircle(ui.X(cx + (float) Math.cos(a) * 7), ui.Y(cy + (float) Math.sin(a) * 7), 5.5f * ui.s, p);
                        }
                        p.setColor(0xFFFFB300);
                        c.drawCircle(ui.X(cx), ui.Y(cy), 4 * ui.s, p);
                    }
                    break;
                }
                case '.':
                    if (hs % 5 == 0) {
                        p.setColor(0x33558B2F);
                        float cx = l + 20 + hs % 60, cy = tp + 30 + (hs >> 5) % 50;
                        c.drawCircle(ui.X(cx), ui.Y(cy), 4 * ui.s, p);
                        c.drawCircle(ui.X(cx + 8), ui.Y(cy - 4), 4 * ui.s, p);
                    }
                    break;
            }
        }

        /** 高草：几簇草叶，会随风轻轻摇；front = 只画格子下半截（盖住站在里面的脚）。 */
        private void grass(Canvas c, float l, float tp, int x, int y, int map, boolean front) {
            Paint p = ui.paint;
            p.setColor(map == World.VALLEY ? 0xFF8D7B55 : 0xFF558B2F);
            for (int i = 0; i < 6; i++) {
                int row = i / 3;
                if (front && row == 0) continue;
                float bx = l + 18 + (i % 3) * 32 + (row == 1 ? 14 : 0), by = tp + 44 + row * 40;
                float sway = (float) Math.sin(time * 2.2f + x * 0.9f + y * 0.7f + i) * 4;
                ui.path.reset();
                ui.path.moveTo(ui.X(bx - 14), ui.Y(by));
                ui.path.lineTo(ui.X(bx - 8 + sway), ui.Y(by - 30));
                ui.path.lineTo(ui.X(bx - 2), ui.Y(by - 8));
                ui.path.lineTo(ui.X(bx + 2 + sway), ui.Y(by - 36));
                ui.path.lineTo(ui.X(bx + 6), ui.Y(by - 8));
                ui.path.lineTo(ui.X(bx + 12 + sway), ui.Y(by - 28));
                ui.path.lineTo(ui.X(bx + 16), ui.Y(by));
                ui.path.close();
                c.drawPath(ui.path, p);
            }
        }

        private void drawObject(Canvas c, int map, int x, int y) {
            char t = World.tile(map, x, y);
            float l = wx(x * TS), tp = wy(y * TS);
            Paint p = ui.paint;
            switch (t) {
                case 'T': {
                    p.setColor(0xFF6D4C41);
                    ui.rect.set(ui.X(l + 40), ui.Y(tp + 50), ui.X(l + 60), ui.Y(tp + 96));
                    c.drawRoundRect(ui.rect, 6 * ui.s, 6 * ui.s, p);
                    p.setColor(map == World.FESTIVAL ? 0xFF66BB6A : 0xFF388E3C);
                    c.drawCircle(ui.X(l + 50), ui.Y(tp + 30), 46 * ui.s, p);
                    p.setColor(map == World.FESTIVAL ? 0xFF81C784 : 0xFF43A047);
                    c.drawCircle(ui.X(l + 38), ui.Y(tp + 18), 26 * ui.s, p);
                    p.setColor(0x33FFFFFF);
                    c.drawCircle(ui.X(l + 34), ui.Y(tp + 12), 12 * ui.s, p);
                    break;
                }
                case '#': {
                    p.setColor(0xFF8D8D8D);
                    ui.rect.set(ui.X(l + 4), ui.Y(tp + 10), ui.X(l + 96), ui.Y(tp + 98));
                    c.drawRoundRect(ui.rect, 28 * ui.s, 28 * ui.s, p);
                    p.setColor(0xFFA8A8A8);
                    ui.rect.set(ui.X(l + 12), ui.Y(tp + 14), ui.X(l + 70), ui.Y(tp + 60));
                    c.drawRoundRect(ui.rect, 20 * ui.s, 20 * ui.s, p);
                    p.setColor(0x33FFFFFF);
                    ui.rect.set(ui.X(l + 22), ui.Y(tp + 22), ui.X(l + 44), ui.Y(tp + 34));
                    c.drawRoundRect(ui.rect, 6 * ui.s, 6 * ui.s, p);
                    break;
                }
                case 'H':
                    if (World.tile(map, x, y + 1) != 'H' && World.tile(map, x - 1, y) != 'H') house(c, map, x, y);
                    break;
                case 'P':
                    if (World.tile(map, x, y + 1) != 'P' && World.tile(map, x - 1, y) != 'P') stage(c, map, x, y);
                    break;
                case 'Y': healTree(c, l, tp); break;
                case '1': case '2': case '3': gate(c, l, tp, t - '0'); break;
            }
        }

        private void house(Canvas c, int map, int x, int y) {
            int bw = 0, bh = 0;
            while (World.tile(map, x + bw, y) == 'H') bw++;
            while (World.tile(map, x, y - bh) == 'H') bh++;
            float l = wx(x * TS), r = l + bw * TS, b = wy((y + 1) * TS), tp = b - bh * TS;
            Paint p = ui.paint;
            int[] roofs = {0xFFE57373, 0xFF64B5F6, 0xFFFFB74D, 0xFF9575CD};
            int roof = roofs[(x + y) % 4];
            p.setColor(0xFFFFF3E0);
            ui.rect.set(ui.X(l + 10), ui.Y(tp + 60), ui.X(r - 10), ui.Y(b - 4));
            c.drawRect(ui.rect, p);
            p.setColor(roof);
            ui.path.reset();
            ui.path.moveTo(ui.X(l - 6), ui.Y(tp + 74));
            ui.path.lineTo(ui.X((l + r) / 2), ui.Y(tp - 20));
            ui.path.lineTo(ui.X(r + 6), ui.Y(tp + 74));
            ui.path.close();
            c.drawPath(ui.path, p);
            p.setColor(0xFF8D6E63);   // 门
            ui.rect.set(ui.X((l + r) / 2 - 22), ui.Y(b - 66), ui.X((l + r) / 2 + 22), ui.Y(b - 4));
            c.drawRoundRect(ui.rect, 10 * ui.s, 10 * ui.s, p);
            p.setColor(0xFF81D4FA);   // 窗
            ui.rect.set(ui.X(l + 26), ui.Y(b - 80), ui.X(l + 62), ui.Y(b - 46));
            c.drawRoundRect(ui.rect, 6 * ui.s, 6 * ui.s, p);
            ui.rect.set(ui.X(r - 62), ui.Y(b - 80), ui.X(r - 26), ui.Y(b - 46));
            c.drawRoundRect(ui.rect, 6 * ui.s, 6 * ui.s, p);
        }

        private void stage(Canvas c, int map, int x, int y) {
            int bw = 0, bh = 0;
            while (World.tile(map, x + bw, y) == 'P') bw++;
            while (World.tile(map, x, y - bh) == 'P') bh++;
            float l = wx(x * TS), r = l + bw * TS, b = wy((y + 1) * TS), tp = b - bh * TS;
            Paint p = ui.paint;
            p.setColor(0xFF8D6E63);
            ui.rect.set(ui.X(l), ui.Y(tp + 60), ui.X(r), ui.Y(b));
            c.drawRoundRect(ui.rect, 14 * ui.s, 14 * ui.s, p);
            p.setColor(0xFFBCAAA4);
            ui.rect.set(ui.X(l), ui.Y(tp + 40), ui.X(r), ui.Y(tp + 80));
            c.drawRoundRect(ui.rect, 14 * ui.s, 14 * ui.s, p);
            // 彩旗
            int[] cols = {0xFFFF8A80, 0xFFFFD54F, 0xFF81C784, 0xFF64B5F6, 0xFFBA68C8};
            p.setColor(0xFF5D4037);
            c.drawRect(ui.X(l + 6), ui.Y(tp - 50), ui.X(l + 14), ui.Y(tp + 50), p);
            c.drawRect(ui.X(r - 14), ui.Y(tp - 50), ui.X(r - 6), ui.Y(tp + 50), p);
            int n = 9;
            for (int i = 0; i < n; i++) {
                float fxp = l + 10 + (r - l - 20) * (i + 0.5f) / n, sag = (float) Math.sin((i + 0.5f) / n * Math.PI) * 26;
                float fy = tp - 46 + sag + (float) Math.sin(time * 3 + i) * 3;
                p.setColor(cols[i % 5]);
                ui.path.reset();
                ui.path.moveTo(ui.X(fxp - 14), ui.Y(fy)); ui.path.lineTo(ui.X(fxp + 14), ui.Y(fy)); ui.path.lineTo(ui.X(fxp), ui.Y(fy + 26));
                ui.path.close();
                c.drawPath(ui.path, p);
            }
            ui.txt(c, "🎉 节日舞台 🎉", (l + r) / 2, tp + 72, 30, 0xFF5D4037, 0);
        }

        private void healTree(Canvas c, float l, float tp) {
            Paint p = ui.paint;
            float glow = 0.5f + 0.5f * (float) Math.sin(time * 2);
            p.setColor(MonUi.alpha(0xFFFFF59D, 0.25f + 0.2f * glow));
            c.drawCircle(ui.X(l + 50), ui.Y(tp - 40), (130 + 8 * glow) * ui.s, p);
            p.setColor(0xFF795548);
            ui.rect.set(ui.X(l + 34), ui.Y(tp - 10), ui.X(l + 66), ui.Y(tp + 96));
            c.drawRoundRect(ui.rect, 10 * ui.s, 10 * ui.s, p);
            p.setColor(0xFF43A047);
            c.drawCircle(ui.X(l + 50), ui.Y(tp - 60), 84 * ui.s, p);
            c.drawCircle(ui.X(l - 10), ui.Y(tp - 20), 52 * ui.s, p);
            c.drawCircle(ui.X(l + 110), ui.Y(tp - 20), 52 * ui.s, p);
            p.setColor(0xFF66BB6A);
            c.drawCircle(ui.X(l + 30), ui.Y(tp - 90), 44 * ui.s, p);
            // 粉色小花
            p.setColor(0xFFF8BBD0);
            for (int i = 0; i < 9; i++) {
                double a = i * 2.4;
                float rr = 30 + (i * 17) % 60;
                c.drawCircle(ui.X(l + 50 + (float) Math.cos(a) * rr), ui.Y(tp - 50 + (float) Math.sin(a) * rr * 0.7f), 9 * ui.s, p);
            }
            // 笑脸
            p.setColor(0xFF4E342E);
            c.drawCircle(ui.X(l + 42), ui.Y(tp + 30), 4 * ui.s, p);
            c.drawCircle(ui.X(l + 58), ui.Y(tp + 30), 4 * ui.s, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * ui.s);
            ui.rect.set(ui.X(l + 42), ui.Y(tp + 32), ui.X(l + 58), ui.Y(tp + 46));
            c.drawArc(ui.rect, 20, 140, false, p);
            p.setStyle(Paint.Style.FILL);
        }

        private void gate(Canvas c, float l, float tp, int need) {
            Paint p = ui.paint;
            boolean open = g.badges >= need;
            p.setColor(0xFF8D6E63);
            c.drawRect(ui.X(l + 2), ui.Y(tp + 14), ui.X(l + 16), ui.Y(tp + 96), p);
            c.drawRect(ui.X(l + 84), ui.Y(tp + 14), ui.X(l + 98), ui.Y(tp + 96), p);
            if (!open) {
                p.setColor(0xFFBCAAA4);
                c.drawRect(ui.X(l + 2), ui.Y(tp + 36), ui.X(l + 98), ui.Y(tp + 50), p);
                c.drawRect(ui.X(l + 2), ui.Y(tp + 66), ui.X(l + 98), ui.Y(tp + 80), p);
                ui.panel(c, l + 24, tp + 26, l + 76, tp + 72, 0xFFFFF8E1, 10);
                ui.txt(c, String.valueOf(need), l + 50, tp + 62, 34, 0xFF6D4C41, 0);
            } else {
                ui.txt(c, "✓", l + 50, tp + 60, 30, 0xAAFFFFFF, 0);
            }
        }

        private void drawNpc(Canvas c, World.Npc n) {
            int d = n.dir;
            // 跟玩家说话时转过来
            if (!dlg.isEmpty() && Math.abs(n.x - tx) + Math.abs(n.y - ty) == 1) d = tx > n.x ? 1 : tx < n.x ? 3 : ty > n.y ? 2 : 0;
            drawToon(c, npcToon(n), wx(n.x * TS + 50), wy(n.y * TS + 92), d);
            if (n.kind == World.NPC_TRAINER && g != null && !trainerBeaten(n.trainer)) {
                boolean locked = n.trainer == 3 && g.badges < 3;
                if (!locked) {
                    float jump = MonUi.easeOutBounce((time * 0.8f) % 1) * 10;
                    ui.panel(c, wx(n.x * TS + 30), wy(n.y * TS - 72 - jump), wx(n.x * TS + 70), wy(n.y * TS - 26 - jump), 0xFFFFFFFF, 14);
                    ui.txt(c, "！", wx(n.x * TS + 50), wy(n.y * TS - 38 - jump), 34, 0xFFE53935, 0);
                }
            }
        }

        private void drawPlayer(Canvas c) {
            float sx = wx(px * TS + 50), sy = wy(py * TS + 92);
            drawToon(c, hero, sx, sy, dir);
            if (World.tile(g.map, Math.round(px), Math.round(py)) == ',') grass(c, wx(Math.round(px) * TS), wy(Math.round(py) * TS), Math.round(px), Math.round(py), g.map, true);
        }

        private void drawFollower(Canvas c) {
            Mon m = g.team[0];
            float moving = Math.min(1, (Math.abs(fx - fpx) + Math.abs(fy - fpy)) * 4);
            float hop = -Math.abs((float) Math.sin(time * 9)) * 8 * moving - Math.abs((float) Math.sin(time * 2)) * 2;
            float sx = wx(fpx * TS + 50), sy = wy(fpy * TS + 94);
            boolean flip = px > fpx + 0.05f;
            ui.art.draw(c, m.sp, ui.X(sx), ui.Y(sy + hop), 62 * ui.s, flip, time, m.hp <= 0 ? Art.FACE_SLEEP : Art.FACE_NORMAL, 255, false);
            if (World.tile(g.map, Math.round(fpx), Math.round(fpy)) == ',') grass(c, wx(Math.round(fpx) * TS), wy(Math.round(fpy) * TS), Math.round(fpx), Math.round(fpy), g.map, true);
        }

        /** 主角 / 镇上的人：共享角色库 Toon。脚底在 (x, y)，虚拟坐标。 */
        private Toon npcToon(World.Npc n) {
            Toon k = npcToons.get(n);
            if (k == null) {
                k = new Toon();
                k.shirt = n.color;
                k.pants = Toon.dark(n.color, 0.55f);
                switch (n.hat) {
                    case 0: k.hairStyle = Toon.HAIR_PIGTAIL; k.hair = 0xFF6D4C41; k.skirt = true; break;           // 长发
                    case 1: k.hat = Toon.HAT_CAP; k.hatColor = 0xFF5C6BC0; k.hair = 0xFF4E342E; break;             // 帽子
                    case 3: k.hairStyle = Toon.HAIR_BOB; k.hat = Toon.HAT_BEANIE; k.hatColor = 0xFFFFEB3B; break;  // 发带
                    case 4: k.hat = Toon.HAT_CROWN; k.hair = 0xFF5E35B1; break;                                    // 星星王冠
                    default: k.hairStyle = Toon.HAIR_SHORT; k.hair = 0xFF4E342E; break;                           // 短发
                }
                k.skin = (n.x + n.y) % 3 == 0 ? 0xFFF1C7A5 : 0xFFFFDDC1;
                k.rebuild();
                npcToons.put(n, k);
            }
            return k;
        }

        /** d：0 上 1 右 2 下 3 左。左右走画侧面，上下走画正面。 */
        private void drawToon(Canvas c, Toon k, float x, float y, int d) {
            if (d == 1) k.face = 1; else if (d == 3) k.face = -1;
            k.lookFront = d == 0 || d == 2;   // 上下走没有侧面，用正面；左右走才是侧面
            k.draw(c, ui.X(x), ui.Y(y), 132 * ui.s);
        }

        private void drawWorldHud(Canvas c) {
            Ui k = ui.kit;
            k.pill(c, 24, 18, 270, "📍", World.AREA_NAME[g.map], 0xFF66BB6A, 0);
            StringBuilder sb = new StringBuilder("徽章 ");
            for (int i = 0; i < 3; i++) sb.append(i < g.badges ? World.TRAINER_ICON[i] : "○");
            k.pill(c, 306, 18, 300, null, sb.toString(), 0xFFFFB300, 0);
            k.pill(c, 618, 18, 170, "🍓", String.valueOf(g.berries), 0xFFFF5C8A, 0);
            if (baby) k.pill(c, 800, 18, 270, "👶", "宝宝模式", 0xFF7E8CE0, 0);
            // 右上角：队伍小头像
            float rx = MonUi.W - 30;
            for (int i = Save.TEAM - 1; i >= 0; i--) {
                Mon m = g.team[i];
                k.panel(c, rx - 70, 12, rx, 82, 20, 0xFFFFF8E1);
                if (m != null) {
                    ui.art.draw(c, m.sp, ui.X(rx - 35), ui.Y(66), 44 * ui.s, false, time, m.hp <= 0 ? Art.FACE_SLEEP : Art.FACE_NORMAL, 255, false);
                    ui.bar(c, rx - 62, 72, 54, 6, m.hp / (float) m.maxHp(), MonUi.hpColor(m.hp / (float) m.maxHp()));
                }
                rx -= 78;
            }
        }

        private void drawDialog(Canvas c) {
            String[] line = dlg.get(0);
            float e = MonUi.easeOutBack(dlgOpen);
            c.save();
            c.translate(0, (1 - e) * 200 * ui.s);
            float l = 80, t = 650, r = MonUi.W - 80, b = 870;
            ui.kit.panel(c, l, t, r, b, 30, 0xFFFFFDF5);
            if (!line[0].isEmpty()) {
                float nw = ui.pw(line[0], 30);
                ui.panel(c, l + 30, t - 26, l + 30 + nw, t + 26, 0xFFFF8A65, 26);
                ui.txt(c, line[0], l + 30 + nw / 2, t + 11, 30, 0xFFFFFFFF, 0);
            }
            // 字一个个冒出来（很快），整句淡入
            ArrayList<String> ls = ui.wrap(line[1], 42, r - l - 100);
            int shown = (int) (dlgT * 60);
            int used = 0;
            for (int i = 0; i < ls.size() && i < 3; i++) {
                String s = ls.get(i);
                int n = Math.max(0, Math.min(s.length(), shown - used));
                used += s.length();
                if (n > 0) ui.txt(c, s.substring(0, n), l + 50, t + 76 + i * 58, 42, 0xFF4E342E, -1);
            }
            if (dlgT > 0.3f) {
                float bob = MonUi.easeOutCubic((time * 1.5f) % 1) * 8;
                ui.txt(c, "▼", r - 50, b - 26 + bob, 30, MonUi.alpha(0xFFFF7043, 0.6f + 0.4f * (float) Math.sin(time * 6)), 0);
            }
            c.restore();
        }

        private void drawTransition(Canvas c, int w, int h) {
            float dur = transKind == 1 ? 0.55f : 0.35f;
            float k = transT < dur ? MonUi.easeInCubic(transT / dur) : 1 - MonUi.easeOutCubic((transT - dur) / dur);
            Paint p = ui.paint;
            if (transKind == 1) {   // 遇到小怪物：一圈圈圆点盖住屏幕
                p.setColor(0xFF263238);
                float cell = 100 * ui.s;
                for (float yy = 0; yy < h + cell; yy += cell) for (float xx = 0; xx < w + cell; xx += cell) {
                    float d = (Math.abs(xx - w / 2f) + Math.abs(yy - h / 2f)) / (w + h) * 0.8f;
                    float rr = MonUi.clamp01(k * 1.6f - d) * cell * 0.75f;
                    if (rr > 0) c.drawCircle(xx, yy, rr, p);
                }
            } else {
                p.setColor(Color.argb((int) (255 * k), 20, 24, 30));
                c.drawRect(0, 0, w, h, p);
            }
        }

        private void cardButtons(Canvas c, String[] items, float cy) {
            int n = items.length;
            float bw = 230, gap = 30, total = n * bw + (n - 1) * gap;
            for (int i = 0; i < n; i++) {
                float f = n == 1 ? 1 : i == 0 ? focus0 : i == 1 ? focus1 : focus2;
                ui.kit.button(c, 800 - total / 2 + bw / 2 + i * (bw + gap), cy, bw, 82, items[i], i == 0 ? 0xFF4CAF50 : i == 1 ? 0xFFFF9F43 : 0xFF42A5F5, f);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            Ui k = ui.kit;
            float cx = MonUi.W / 2;
            int accent = card == C_CHAMP ? 0xFFFFB300 : card == C_CONFIRM ? 0xFFFF7043 : card == C_TITLE ? 0xFF66BB6A : 0xFF42A5F5;
            float ch = card == C_TITLE || card == C_CHAMP ? 600 : 520;
            k.beginCard(c, cardT * 0.38f, 960, ch, accent);
            float t = 450 - ch / 2;
            String m0 = "▲ 音乐：" + (musicOn ? "开" : "关"), m1 = "▼ 音效：" + (soundOn ? "开" : "关");
            int ink = 0xFF8D6E63;
            switch (card) {
                case C_TITLE: {
                    cardHero.draw(c, ui.X(390), ui.Y(t + 230), 150 * ui.s);
                    ui.art.draw(c, 0, ui.X(1210), ui.Y(t + 230), 90 * ui.s, false, time, Art.FACE_HAPPY, 255, false);
                    k.title(c, "小怪物伙伴", cx, t + 125, 84, 0xFF43A047);
                    k.center(c, "和小怪物交朋友，一起去冒险！", cx, t + 190, 34, ink);
                    if (saved != null) {
                        k.center(c, "徽章 " + saved.badges + "/3 · 好朋友 " + saved.ownCount() + "/24" + (saved.champ > 0 ? " · 🏆" : ""), cx, t + 248, 30, 0xFFFF7043);
                        cardButtons(c, new String[]{"继续冒险", "新的冒险"}, t + 345);
                    } else cardButtons(c, new String[]{"开始冒险"}, t + 335);
                    k.center(c, "◀ ▶ 选择 · OK " + (saved != null ? "确定" : "开始"), cx, t + 448, 30, Ui.INK);
                    k.hints(c, t + 530, m0, m1, "返回 退出");
                    break;
                }
                case C_CONFIRM:
                    cardHero.draw(c, ui.X(390), ui.Y(t + 220), 140 * ui.s);
                    k.title(c, "重新开始？", cx, t + 125, 72, 0xFFFF7043);
                    k.center(c, "之前的冒险会被清掉哦。", cx, t + 205, 36, ink);
                    k.button(c, 680, t + 320, 220, 82, "OK 确定", 0xFFFF7043, 1);
                    k.button(c, 920, t + 320, 220, 82, "返回 不要", 0xFF42A5F5, 0);
                    k.hints(c, t + 450, m0, m1);
                    break;
                case C_PAUSE:
                    cardHero.draw(c, ui.X(390), ui.Y(t + 210), 140 * ui.s);
                    k.title(c, "休息一下", cx, t + 115, 72, 0xFF42A5F5);
                    k.center(c, "徽章 " + g.badges + "/3 · 好朋友 " + g.ownCount() + "/24 · 🍓 " + g.berries, cx, t + 180, 32, 0xFFFF7043);
                    cardButtons(c, new String[]{"继续", "伙伴", "图鉴"}, t + 285);
                    k.center(c, "◀ ▶ 选择，OK 确定　再按 返回 退出（会自动保存）", cx, t + 385, 28, ink);
                    k.hints(c, t + 455, m0, m1);
                    break;
                case C_BPAUSE:
                    cardHero.draw(c, ui.X(390), ui.Y(t + 210), 140 * ui.s);
                    k.title(c, "暂停", cx, t + 120, 72, 0xFF42A5F5);
                    k.center(c, mode == M_BATTLE ? "比赛先停一下，小怪物们在等你～" : "先休息一下，小怪物们在等你～", cx, t + 195, 34, ink);
                    k.button(c, cx, t + 300, 260, 84, "OK 继续", 0xFF4CAF50, 1);
                    k.hints(c, t + 440, m0, m1, "返回 退出");
                    break;
                case C_CHAMP: {
                    float pulse = 1 + 0.05f * (float) Math.sin(time * 4);
                    c.save(); c.scale(pulse, pulse, ui.X(cx), ui.Y(t + 110));
                    k.title(c, "🏆 节日冠军！", cx, t + 130, 80, 0xFFFFA000);
                    c.restore();
                    k.center(c, "你和小怪物伙伴们是最棒的！", cx, t + 200, 36, ink);
                    float x0 = cx - 300;
                    for (int i = 0; i < Save.TEAM; i++) {
                        Mon m = g.team[i];
                        if (m == null) continue;
                        float hop = Math.abs((float) Math.sin(time * 5 + i)) * 20;
                        ui.art.draw(c, m.sp, ui.X(x0 + i * 200), ui.Y(t + 420 - hop), 100 * ui.s, false, time, Art.FACE_HAPPY, 255, false);
                    }
                    k.button(c, cx, t + 515, 320, 80, "OK 继续冒险", 0xFF4CAF50, 1);
                    break;
                }
            }
            k.endCard(c);
        }
    }
}
