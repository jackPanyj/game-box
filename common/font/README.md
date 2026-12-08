# 字体

`wenkai.ttf` 是 [霞鹜文楷](https://github.com/lxgw/LxgwWenKai) Medium（v1.530）的子集：只保留了游戏里用到的字，加上 GB2312 一级常用字，以及常用标点和符号，约 2 MB。盒子和所有游戏都用它，打合集包时 `build-bundle.sh` 会把它放进 `assets/font/`。

- 授权：SIL Open Font License 1.1，全文见 `OFL.txt`。
- 子集属于“修改版”，按 OFL 的保留字体名条款，字体内部名称已经改成 `GameBox Kai`，版权声明原样保留。
- 游戏里加了新字之后要重新生成子集：收集 `tv*/src`、`tv*/res`、`tv*/assets` 里的文字，再用 fonttools 的 `pyftsubset` 从原版 `LXGWWenKai-Medium.ttf` 裁剪（`--layout-features='kern,tnum,pnum,palt,halt,vert' --no-hinting --desubroutinize`），然后照上面改内部名称。不重新生成也不会显示成方块：没收进去的字由系统字体补上。
- 单独安装的游戏 APK 不带这个文件，用系统字体。
