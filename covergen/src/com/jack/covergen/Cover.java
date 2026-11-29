package com.jack.covergen;

import android.graphics.Canvas;

/** 一张游戏封面：在 1600×900 虚拟画布上画一幅海报（不写字，名字由游戏盒子显示在卡片下面）。 */
interface Cover {
    /** 游戏目录名，例如 "tvhop" */
    String id();
    /** 画封面。k 里有画布、Ui、常用的背景和道具画法。 */
    void draw(Kit k);
}
