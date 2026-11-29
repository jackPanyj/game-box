import json,re
from gen_kids import cell as kcell, front_head, side_head, P_, M, rot, add, HS, ANK, KP
from gen_an import front as afront, side as aside, row as arow
css=open('svg.css').read()
defs=''.join(open(f).read() for f in ('p1_defs_base.html','p2_kids.html','p3_animals.html','p4_side.html'))

KIDS=[
 (1,'小米','男孩 · 浅肤色','棕色刺猬头，天蓝连帽衫，藏青长裤，橙色运动鞋','活泼好动、爱跑','标准身材，略瘦'),
 (2,'朵朵','女孩 · 深肤色','黑色双团子头配粉发圈，薰衣草连衣裙，芥黄打底裤，粉色鞋','爱笑、爱蹦跳','个子小、身子轻'),
 (3,'阿宝','男孩 · 小麦肤色','红色棒球帽，白T恤配牛仔背带裤，奶白球鞋','胆子大、爱冒险','肩膀宽、结实'),
 (4,'糖糖','女孩 · 白皙带雀斑','姜红高马尾，绿毛衣配珊瑚色百褶裙，芥黄鞋','爱表现、爱挥手','标准身材'),
 (5,'乐乐','男孩 · 棕肤色','黑色卷发加圆框眼镜，橙色马甲配青绿衬衫，卡其裤','爱动脑筋、爱观察','高高瘦瘦'),
 (6,'小雪','女孩 · 暖黄肤色','黑色波波头，薄荷绒线帽（白绒球），粉外套配珊瑚围巾','怕冷、爱撒娇','矮矮圆圆（厚外套）'),
]
POSE=['正面站立','侧面走','侧面跑','侧面起跳','开心','难过','挥手']
SADV={1:'难过：低头揉眼',2:'难过：双手交叠、脚尖内扣',3:'难过：手背身后、踢脚尖',4:'难过：双手捂眼哭',5:'难过：垂肩耷拉手',6:'难过：抱紧自己'}
ANIM=[('cat','橘橘','小猫','橘色虎斑，额头三道纹，粉耳朵，细胡须'),
 ('bear','团团','小熊','圆耳朵，奶油色口鼻，憨厚壮实'),
 ('rab','糯米','小兔','长耳朵粉内耳，两颗小门牙，白色绒球尾'),
 ('dog','豆豆','小狗','垂耳，一只眼圈深棕，口鼻奶油色'),
 ('fox','火火','小狐狸','尖耳深色内耳，白脸颊，蓬松尾巴白尖，深色袜子'),
 ('mou','吱吱','小老鼠','圆大粉耳，尖口鼻，细长粉尾巴，个头最小'),
 ('chk','啾啾','小鸡','圆鼓鼓的蛋形身体，头顶小呆毛，橙色小嘴，翅膀当手'),
 ('frg','呱呱','青蛙','眼睛长在头顶，大嘴巴，扁扁的身体，大脚蹼'),
 ('m1','噗噗','蓝色团子','圆球身体，头顶黄色触角，两侧小耳鳍，一颗小门牙'),
 ('m2','咕噜','紫色团子','胖水滴形，独眼大眼睛，两只小尖角，两颗小獠牙')]
APOSE=['正面站立','侧面走','侧面跑','开心','难过']

def kid_cell(n,i):
    return f'<svg class="cs k{n}" viewBox="4 -40 192 290" style="width:100%;display:block" role="img" aria-label="{POSE[i]}">{kcell(n,i)}</svg>'
def an_row(s):
    cw=240
    cells=[('front','s'),('side','w'),('side','r'),('front','h'),('front','d')]
    o=f'<svg class="cs a-{s}" viewBox="0 0 1200 206" style="width:100%;display:block" role="img" aria-label="五个姿势">'
    for i,(v,p) in enumerate(cells):
        inner=afront(s,p) if v=='front' else aside(s,p)
        o+=f'<g transform="translate({i*cw+(20 if v=="front" else 0)} 0)">{inner}</g>'
    return o+'</svg>'

EXPR=[('开心','h'),('兴奋','x'),('难过','s'),('惊讶','u'),('疑惑','p'),('犯困','z'),('害怕 · 哎呀','f'),('勇敢','b')]
def expr_grid(n,view):
    out='<div class="eg">'
    for name,f in EXPR:
        if view=='F': inner=front_head(n,f)
        else: inner=side_head(n,f)
        out+=f'<div class="ec"><svg class="cs k{n}" viewBox="26 6 148 104" style="width:100%;display:block" role="img" aria-label="{name}">{inner}</svg><span>{name}</span></div>'
    return out+'</div>'

# ---------- scene ----------
def K(n,i,x,gy,sc=1):
    return f'<g class="k{n}" transform="translate({x-100*sc:.1f} {gy-242*sc:.1f}) scale({sc})">{kcell(n,i)}</g>'
def AS(s,gait,x,gy,sc=1):
    return f'<g class="a-{s}" transform="translate({x-120*sc:.1f} {gy-196*sc:.1f}) scale({sc})">{aside(s,gait)}</g>'
def AF(s,pose,x,gy,sc=1):
    return f'<g class="a-{s}" transform="translate({x-100*sc:.1f} {gy-196*sc:.1f}) scale({sc})">{afront(s,pose)}</g>'
def cloud(x,y,s=1):
    return f'<g transform="translate({x} {y}) scale({s})"><path d="M-70 24 Q-96 24 -92 2 Q-88 -18 -62 -14 Q-56 -42 -22 -40 Q4 -58 30 -34 Q62 -40 70 -10 Q98 -6 92 16 Q90 26 70 24Z" fill="#fff"/><path d="M-70 24 Q-60 14 -30 16 Q10 12 40 18 Q66 12 70 24Z" fill="#DDEFFC"/></g>'
def flower(x,y,c,s=1):
    return f'<g transform="translate({x} {y}) scale({s})"><path d="M0 0 L0 22" stroke="#5E9A3C" stroke-width="3.5" stroke-linecap="round"/><g fill="{c}" stroke="#fff" stroke-width="1.5"><circle cx="0" cy="-8" r="6"/><circle cx="8" cy="-2" r="6"/><circle cx="5" cy="7" r="6"/><circle cx="-5" cy="7" r="6"/><circle cx="-8" cy="-2" r="6"/></g><circle r="4.5" fill="#FFD35A"/></g>'
def tuft(x,y,s=1):
    return f'<path transform="translate({x} {y}) scale({s})" d="M0 0 Q-4 -14 -9 -18 Q-1 -14 2 -4 Q4 -16 10 -22 Q8 -10 8 0Z" fill="#6FB247"/>'
scene=f'''<svg viewBox="0 0 1600 900" class="cs" style="width:100%;display:block;border-radius:22px" role="img" aria-label="游戏场景示意">
<defs><linearGradient id="sky" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#7FCBF5"/><stop offset=".62" stop-color="#CDEEFF"/><stop offset="1" stop-color="#F3FBE6"/></linearGradient>
<linearGradient id="grs" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#A8DB72"/><stop offset="1" stop-color="#78BE4E"/></linearGradient></defs>
<rect width="1600" height="900" fill="url(#sky)"/>
<circle cx="1390" cy="140" r="104" fill="#FFF3B0" opacity=".45"/><circle cx="1390" cy="140" r="68" fill="#FFE27A"/>
{cloud(260,150,1.1)}{cloud(760,110,.8)}{cloud(1100,230,1.0)}{cloud(1500,380,.7)}{cloud(90,360,.7)}
<path d="M0 600 Q220 480 470 580 Q700 660 920 560 Q1180 450 1600 590 L1600 900 L0 900Z" fill="#C6EA9C"/>
<path d="M0 660 Q300 570 620 650 Q960 720 1260 620 Q1460 570 1600 630 L1600 900 L0 900Z" fill="#AEE07D"/>
<g transform="translate(1470 520)"><rect x="-14" y="30" width="28" height="120" rx="12" fill="#B98160"/><path d="M-14 60 Q-14 148 -6 150 L-14 150Z" fill="#8E5C42" opacity=".5"/><circle cx="0" cy="0" r="86" fill="#7BC95A"/><circle cx="-52" cy="38" r="52" fill="#6DBB4F"/><circle cx="54" cy="34" r="56" fill="#7BC95A"/><circle cx="-20" cy="-30" r="30" fill="#92D86F" opacity=".7"/><circle cx="-30" cy="10" r="9" fill="#EF5B4D"/><circle cx="34" cy="-8" r="9" fill="#EF5B4D"/><circle cx="46" cy="52" r="9" fill="#EF5B4D"/></g>
<rect y="680" width="1600" height="220" fill="url(#grs)"/>
<path d="M0 700 Q400 690 800 700 T1600 698" stroke="#92D060" stroke-width="3" fill="none" opacity=".6"/>
{tuft(90,720)}{tuft(640,700,.8)}{tuft(930,730)}{tuft(1370,716)}{tuft(300,860,1.2)}{tuft(1240,870,1.2)}{tuft(780,880,1.1)}
{flower(60,810,'#FF8FB3')}{flower(130,840,'#FFD35A',.9)}{flower(560,850,'#fff',.9)}{flower(1010,845,'#FF8FB3')}{flower(1090,870,'#A98BE0',.9)}{flower(1530,820,'#FFD35A')}{flower(760,725,'#fff',.7)}{flower(1330,735,'#FF8FB3',.7)}
<!-- back row -->
{K(6,0,300,742,.82)}{AF('m2','s',470,742,.72)}{K(5,1,610,742,.82)}{AS('bear','w',890,740,.8)}{AF('chk','s',1330,742,.7)}
<!-- front row -->
{K(1,1,200,846)}{AS('cat','w',440,846)}{K(2,2,730,846)}{AS('rab','r',1010,846)}{K(3,3,1230,846)}{K(4,6,1440,846)}
<!-- small ones in the front corners -->
{AF('frg','s',90,880,.6)}{AF('m1','h',620,896,.62)}{AS('fox','w',1330,892,.62)}
</svg>'''

# ---------- style board bits ----------
sphere=f'''<svg viewBox="0 0 480 150" style="width:100%;display:block" class="cs" role="img" aria-label="三步上色">
<g transform="translate(0 0)"><circle cx="70" cy="70" r="48" fill="#FFB347"/><text x="70" y="140" text-anchor="middle" font-size="13" fill="#7A6258">① 平涂底色</text></g>
<g transform="translate(160 0)"><circle cx="70" cy="70" r="48" fill="#FFB347"/><circle cx="70" cy="70" r="48" fill="url(#sh)"/><text x="70" y="140" text-anchor="middle" font-size="13" fill="#7A6258">② 叠形体阴影</text></g>
<g transform="translate(320 0)"><circle cx="70" cy="70" r="48" class="o" style="fill:#FFB347"/><circle cx="70" cy="70" r="48" fill="url(#sh)"/><path d="M42 50 Q52 36 68 34" class="iw" style="stroke-width:4"/><ellipse cx="44" cy="84" rx="8" ry="4.6" class="bl"/><text x="70" y="140" text-anchor="middle" font-size="13" fill="#7A6258">③ 描边+高光线+腮红</text></g></svg>'''

faceBig=f'''<svg class="cs k1" viewBox="40 16 120 100" style="width:100%;display:block" role="img" aria-label="面部画法">
<use href="#hbF1"/><use href="#headF"/><use href="#fF-n"/><use href="#hfF1"/>
<g font-size="5" fill="#EF5B4D" font-family="sans-serif" font-weight="700"><circle cx="84" cy="72" r="9" fill="none" stroke="#EF5B4D" stroke-width=".9" stroke-dasharray="2 1.5"/><circle cx="116" cy="72" r="9" fill="none" stroke="#EF5B4D" stroke-width=".9" stroke-dasharray="2 1.5"/>
<ellipse cx="72" cy="84" rx="9" ry="6" fill="none" stroke="#EF5B4D" stroke-width=".9" stroke-dasharray="2 1.5"/><path d="M92 82 Q100 94 108 82" fill="none" stroke="#EF5B4D" stroke-width=".9" stroke-dasharray="2 1.5"/>
<text x="42" y="62">眉</text><text x="42" y="74">眼</text><text x="42" y="90">腮红</text><text x="140" y="94">嘴</text></g></svg>'''

# proportion figure (kid + cat) with guides
def guide(y,label,x2=198):
    return f'<line x1="2" y1="{y}" x2="{x2}" y2="{y}" stroke="#EF5B4D" stroke-width="1" stroke-dasharray="4 3"/><text x="{x2-2}" y="{y-3}" text-anchor="end" font-size="8" fill="#EF5B4D" font-family="sans-serif" font-weight="700">{label}</text>'
P1=P_(1); CHIN=P1['N']+3; TOP=round(CHIN-84*HS); 
prop=f'''<svg viewBox="0 -4 520 262" class="cs" style="width:100%;display:block" role="img" aria-label="比例">
<g class="k1">{kcell(1,0)}</g>
{guide(TOP,f'发顶 y{TOP}')}{guide(round(CHIN),f'下巴 y{round(CHIN)}')}{guide(round(P1["H"]),f'胯 y{round(P1["H"])}')}{guide(241,'地面 y241')}
<g transform="translate(250 28)"><g class="a-cat"><use href="#ftS"/><use href="#abB"/><use href="#ahF-cat"/><use href="#afn"/><use href="#aaS"/></g>
{guide(58,'头顶')}{guide(125,'下巴')}{guide(194,'脚底')}</g>
</svg>'''

# ---------- construction ----------
def dot(x,y): return f'<circle cx="{x}" cy="{y}" r="4" fill="#fff" stroke="#E53935" stroke-width="2"/>'
def badge(x,y,n): return f'<circle cx="{x}" cy="{y}" r="8.5" fill="#222" /><text x="{x}" y="{y+3.6}" text-anchor="middle" font-size="10.5" fill="#fff" font-family="sans-serif" font-weight="700">{n}</text>'
def lim(d,w,c): return f'<path d="{d}" fill="none" stroke="{c}" stroke-width="{w}" stroke-linecap="round" stroke-linejoin="round" opacity=".78"/><path d="{d}" fill="none" stroke="#2b2b2b" stroke-width="1.2" stroke-linecap="round" stroke-dasharray="3 3" opacity=".7"/>'
def call(n,px,py,bx,by,k,tx,ty):
    sx=k*px+tx; sy=k*py+ty
    return f'<line x1="{bx}" y1="{by}" x2="{sx:.0f}" y2="{sy:.0f}" stroke="#222" stroke-width="1.4"/><circle cx="{sx:.0f}" cy="{sy:.0f}" r="3" fill="#222"/>'+badge(bx,by,n)
C={'head':'#FF8A80','torso':'#FFC857','arm':'#4FC3F7','leg':'#81C784','shoe':'#BA68C8','hand':'#FFAB91','ear':'#F48FB1','hair':'#B39DDB'}
# construction overlays: the real figure faded + coloured primitives computed with the same math as gen_kids
import math
def jd(p): return f'<circle cx="{p[0]:.1f}" cy="{p[1]:.1f}" r="2.6" fill="#fff" stroke="#E53935" stroke-width="1"/>'
def bone(pts,col,w):
    d='M'+' L'.join(f'{x:.1f} {y:.1f}' for x,y in pts)
    return f'<path d="{d}" fill="none" stroke="{col}" stroke-width="{w}" stroke-linecap="round" stroke-linejoin="round" opacity=".55"/><path d="{d}" fill="none" stroke="#2b2b2b" stroke-width="1" stroke-dasharray="3 3" opacity=".75"/>'
KT='translate(-40 8) scale(2.55)'
def cpt(p,k=2.55,tx=-40,ty=8): return (p[0]*k+tx,p[1]*k+ty)
def call2(n,p,bx,by):
    x,y=cpt(p); return f'<line x1="{bx}" y1="{by}" x2="{x:.0f}" y2="{y:.0f}" stroke="#222" stroke-width="1.4"/><circle cx="{x:.0f}" cy="{y:.0f}" r="3" fill="#222"/>'+badge(bx,by,n)
P=P1; bx=-2; sx,sy,H=P['sx'],P['sy'],P['H']
SL,SR=add(M(P,79,106,bx),0,0),add(M(P,121,106,bx),0,0); hL,hR=M(P,88,147,bx),M(P,112,147,bx)
hl=(SL[0]-15,SL[1]+45); hr=(SR[0]+15,SR[1]+45); hc=(100+bx,CHIN-34*HS)
conK=f'''<svg viewBox="0 0 520 640" style="width:100%;display:block" class="cs" role="img" aria-label="小朋友构造图（正面）"><g transform="{KT}">
<g class="k1" opacity=".42">{kcell(1,0)}</g>
<ellipse cx="{hc[0]}" cy="{hc[1]:.1f}" rx="{39*HS:.1f}" ry="{34*HS:.1f}" fill="{C['head']}" fill-opacity=".35" stroke="#2b2b2b" stroke-width=".9"/>
<ellipse cx="{hc[0]}" cy="{hc[1]-4:.1f}" rx="{44*HS:.1f}" ry="{40*HS:.1f}" fill="none" stroke="{C['hair']}" stroke-width="1.6" stroke-dasharray="4 3"/>
<g transform="translate({100+bx} {H:.1f}) scale({sx} {sy}) translate(-100 -152)"><use href="#tF" fill="{C['torso']}" fill-opacity=".45" stroke="#2b2b2b" stroke-width=".9"/></g>
{bone([hL,(84,ANK)],C['leg'],P['lw'])}{bone([hR,(hR[0]+8,(hR[1]+ANK)/2+2),(118,ANK)],C['leg'],P['lw'])}
{bone([SL,(SL[0]-15,SL[1]+21),hl],C['arm'],P['aw'])}{bone([SR,(SR[0]+14,SR[1]+21),hr],C['arm'],P['aw'])}
<circle cx="{hl[0]:.1f}" cy="{hl[1]:.1f}" r="8.5" fill="{C['hand']}" fill-opacity=".6" stroke="#2b2b2b" stroke-width=".9"/><circle cx="{hr[0]:.1f}" cy="{hr[1]:.1f}" r="8.5" fill="{C['hand']}" fill-opacity=".6" stroke="#2b2b2b" stroke-width=".9"/>
<ellipse cx="83" cy="233" rx="15.5" ry="9.3" fill="{C['shoe']}" fill-opacity=".5" stroke="#2b2b2b" stroke-width=".9"/><ellipse cx="119" cy="233" rx="15.5" ry="9.3" fill="{C['shoe']}" fill-opacity=".5" stroke="#2b2b2b" stroke-width=".9"/>
{jd(SL)}{jd(SR)}{jd(hL)}{jd(hR)}{jd((84,ANK))}{jd((118,ANK))}{jd((100+bx,P['N']))}
</g>
{call2(1,(hc[0]-30,hc[1]-38),30,50)}{call2(2,(hc[0]-26,hc[1]+18),30,150)}{call2(3,M(P,122,130,bx),484,330)}{call2(4,(SL[0]-13,SL[1]+21),30,300)}{call2(5,hl,30,385)}{call2(6,(85,200),30,480)}{call2(7,(119,233),484,600)}{call2(8,SR,484,220)}
<g font-family="sans-serif" font-size="11" fill="#E53935" font-weight="700"><text x="486" y="{cpt((0,TOP))[1]-4:.0f}" text-anchor="end">发顶 y{TOP}</text><text x="486" y="{cpt((0,CHIN))[1]-4:.0f}" text-anchor="end">下巴 y{CHIN:.0f}</text><text x="486" y="{cpt((0,H))[1]-4:.0f}" text-anchor="end">胯 y{H:.0f}</text><text x="486" y="{cpt((0,241))[1]-4:.0f}" text-anchor="end">地面 y241</text></g>
<g stroke="#E53935" stroke-width="1" stroke-dasharray="5 4" opacity=".8">{''.join(f'<line x1="10" y1="{cpt((0,y))[1]:.0f}" x2="510" y2="{cpt((0,y))[1]:.0f}"/>' for y in (TOP,CHIN,H,241))}</g>
</svg>'''

# side run skeleton (same numbers as gen_kids.s_run)
a=14; c=(100,H)
rS=rot(M(P,103,107),a,c); rN=rot((100,P['N']),a,c); rhf=rot(M(P,99,148),a,c); rhn=rot(M(P,104,148),a,c)
L=P['L']; kf=(rhf[0]+30,rhf[1]+L*.36); af=(kf[0]+6,kf[1]+L*.52); kn=(rhn[0]-10,rhn[1]+L*.48); an=(kn[0]-32,kn[1]-10)
Sf=add(rS,-3,1); re_=(rS[0]+12,rS[1]+24); rh=(rS[0]+32,rS[1]+10); fe=(Sf[0]-17,Sf[1]+17); fh=(Sf[0]-31,Sf[1]+4)
T=lambda p:(p[0]-4,p[1]-8)
conS=f'''<svg viewBox="0 0 520 640" style="width:100%;display:block" class="cs" role="img" aria-label="小朋友构造图（侧面跑）"><g transform="{KT}">
<g class="k1" opacity=".42">{kcell(1,2)}</g>
<g transform="translate(-4 -8)">
{bone([rhf,kf,af],C['leg'],P['lw'])}{bone([Sf,fe,fh],C['arm'],P['aw'])}{bone([rhn,kn,an],C['leg'],P['lw'])}{bone([rS,re_,rh],C['arm'],P['aw'])}
<path d="M100 {H:.1f} L{rN[0]:.1f} {rN[1]:.1f}" stroke="#2b2b2b" stroke-width="1" stroke-dasharray="2 2" opacity=".6"/>
<g transform="rotate({a} 100 {H:.1f}) translate(100 {H:.1f}) scale({sx} {sy}) translate(-100 -152)"><use href="#tS" fill="{C['torso']}" fill-opacity=".4" stroke="#2b2b2b" stroke-width=".9"/></g>
{jd(rS)}{jd(rhn)}{jd(kn)}{jd(kf)}{jd(re_)}{jd(fe)}{jd(rN)}{jd((100,H))}
</g></g>
{call2(1,(rN[0]+30,rN[1]-60),484,90)}{call2(2,T(rS),484,220)}{call2(3,T(rh),484,330)}{call2(4,T(fh),30,250)}{call2(5,T(an),30,450)}{call2(6,T(af),484,520)}
<text x="150" y="634" font-size="11" font-family="sans-serif" fill="#E53935" font-weight="700">躯干前倾 {a}°（绕胯 100,{H:.0f}）</text>
</svg>'''

conA=f'''<svg viewBox="0 0 520 470" style="width:100%;display:block" role="img" aria-label="小动物构造图"><g transform="translate(-14 -26) scale(2.5)">
<path d="M56 124 Q16 120 20 80 Q24 62 40 68" fill="none" stroke="{C['hair']}" stroke-width="12" stroke-linecap="round" opacity=".8"/>
<path d="M140 150 Q130 168 126 184" fill="none" stroke="{C['leg']}" stroke-width="12" stroke-linecap="round" opacity=".5"/><path d="M84 150 Q92 168 98 184" fill="none" stroke="{C['leg']}" stroke-width="12" stroke-linecap="round" opacity=".5"/>
{lim("M128 150 Q134 168 144 184",14,C['leg'])}{lim("M72 150 Q70 168 60 184",14,C['leg'])}
<ellipse cx="147" cy="188" rx="10" ry="6.4" fill="{C['hand']}" stroke="#2b2b2b" stroke-width=".9"/><ellipse cx="58" cy="188" rx="10" ry="6.4" fill="{C['hand']}" stroke="#2b2b2b" stroke-width=".9"/>
<use href="#abS" fill="{C['torso']}" fill-opacity=".85" stroke="#2b2b2b" stroke-width=".9"/>
<path d="M150 70 L162 40 Q176 48 178 68Z" fill="{C['ear']}" opacity=".6" stroke="#2b2b2b" stroke-width=".8"/><path d="M136 72 L132 40 Q150 44 160 62Z" fill="{C['ear']}" opacity=".9" stroke="#2b2b2b" stroke-width=".9"/>
<use href="#ahS" fill="{C['head']}" fill-opacity=".8" stroke="#2b2b2b" stroke-width=".9"/>
<ellipse cx="184" cy="100" rx="13" ry="9.5" fill="#fff" fill-opacity=".8" stroke="#2b2b2b" stroke-width=".8"/>
<circle cx="170" cy="88" r="3" fill="#2b2b2b"/><circle cx="193" cy="96" r="2.4" fill="#E53935"/>
<g fill="#fff" stroke="#E53935" stroke-width="1"><circle cx="128" cy="150" r="2.6"/><circle cx="72" cy="150" r="2.6"/><circle cx="140" cy="96" r="2.6"/><circle cx="56" cy="124" r="2.6"/></g>
<path d="M52 126 L150 126" stroke="#2b2b2b" stroke-width=".7" stroke-dasharray="2 2" opacity=".5"/>
</g>
{call(1,20,78,30,60,2.5,-14,-26)}{call(2,100,110,236,36,2.5,-14,-26)}{call(3,180,80,486,110,2.5,-14,-26)}{call(4,146,50,340,30,2.5,-14,-26)}{call(5,138,168,420,400,2.5,-14,-26)}{call(6,66,168,60,400,2.5,-14,-26)}{call(7,186,100,490,250,2.5,-14,-26)}{call(8,147,188,470,450,2.5,-14,-26)}
</svg>'''

tpl=open('page.html').read()
def swatch(c,n): 
    dark = c.lower() in ('#4a2f2b','#3a2420','#7c57ba','#8e5c42','#9a6240','#6b432b','#2a2024','#26222e','#2b2024','#5a3a28','#3f4f8f','#4a5a8f','#4a86d0','#b9794b')
    return f'<div class="sw" style="background:{c};color:{"#fff" if dark else "#3A2420"}"><b>{n}</b><i>{c}</i></div>'
def sws(lst): return ''.join(swatch(c,n) for n,c in lst)
pal_main=[('描边暖棕','#4A2F2B'),('眼睛墨','#3A2420'),('番茄红','#EF5B4D'),('阳光黄','#FFC247'),('叶子绿','#78C46B'),('天空蓝','#5BB8EA'),('紫藤','#A98BE0'),('糖粉','#FF8FB3'),('薄荷','#6FD3C0'),('橘子','#FF9A3D'),('奶油白','#FFF4E0'),('腮红','#FF7F96')]
pal_skin=[('浅','#F9D3B4'),('白皙','#FFE0C8'),('暖黄','#F0C09A'),('小麦','#E9B58A'),('棕','#B9794B'),('深','#9A6240')]
pal_hair=[('黑','#2A2024'),('深棕','#5A3A28'),('棕','#6B432B'),('姜红','#D7612F'),('金','#E8B04A'),('灰蓝黑','#26222E')]
pal_an=[('橘猫','#FFB347'),('熊棕','#B98160'),('兔白','#FFFFFF'),('狗褐','#E3AE74'),('狐橙','#F77F2E'),('鼠灰','#B3BCCB'),('鸡黄','#FFD95A'),('蛙绿','#7CCB6A'),('噗噗蓝','#5BB8EA'),('咕噜紫','#A07BD8')]
kids_html=''
for n,name,tag,cl,pers,body in KIDS:
    P=P_(n)
    cells=''.join(f'<figure class="kcl">{kid_cell(n,i)}<figcaption>{(SADV[n] if i==5 else POSE[i])}</figcaption></figure>' for i in range(7))
    info=(f'<div class="kinfo"><h3>{n}. {name}</h3><p><b>{tag}</b></p><p>{cl}</p><p><em>性格：{pers}</em></p>'
          f'<p class="kb">体型：{body}<br><code>躯干 {P["sx"]:.2f}×{P["sy"]:.2f} · 腿长 {P["L"]} · 腿粗 {P["lw"]:g} · 臂粗 {P["aw"]:g}</code></p></div>')
    kids_html+=f'<section class="kc"><div class="stage kgrid">{cells}{info}</div></section>'
an_html='<div class="stage ah"><div class="alab"><span></span>'+''.join(f'<span>{p}</span>' for p in APOSE)+'</div>'
for s,name,kind,desc in ANIM:
    an_html+=f'<div class="ar"><div class="an"><b>{name}</b><span>{kind}</span><em>{desc}</em></div><div>{an_row(s)}</div></div>'
an_html+='</div>'
out=tpl
rep={'@@CSS@@':css,'@@DEFS@@':defs,'@@KIDS@@':kids_html,'@@ANIMALS@@':an_html,'@@SCENE@@':scene,'@@SPHERE@@':sphere,'@@FACEBIG@@':faceBig,'@@PROP@@':prop,
'@@E1F@@':expr_grid(1,'F'),'@@E1S@@':expr_grid(1,'S'),'@@E2F@@':expr_grid(2,'F'),'@@E2S@@':expr_grid(2,'S'),
'@@CONK@@':conK,'@@CONS@@':conS,'@@CONA@@':conA,
'@@PALMAIN@@':sws(pal_main),'@@PALSKIN@@':sws(pal_skin),'@@PALHAIR@@':sws(pal_hair),'@@PALAN@@':sws(pal_an)}
for k,v in rep.items(): out=out.replace(k,v)
open('Main.dc.html','w').write(out)
print(len(out))
