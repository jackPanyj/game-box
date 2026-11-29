import math
POSES=["站立","走","跑","起跳","开心","难过","挥手"]
HS=1.15          # head scale vs. the head defs (drawn at 1.0 in p1/p2)
ANK=227          # ankle y; shoe centre 233, sole 241
GROUND=241
# per-kid body: sx/sy = torso scale (wide/narrow, tall/short), L = hip->ankle, lw/aw = leg/arm width
KP={
 1:dict(sx=.96,sy=1.0, L=66,lw=17,  aw=12),    # 小米 standard, a bit slim
 2:dict(sx=.93,sy=.97, L=63,lw=16.5,aw=11.5),  # 朵朵 small & light
 3:dict(sx=1.13,sy=1.02,L=64,lw=18, aw=13),    # 阿宝 broad shoulders, sturdy
 4:dict(sx=1.0,sy=1.0, L=67,lw=17,  aw=12),    # 糖糖 standard
 5:dict(sx=.9, sy=1.07,L=72,lw=15.5,aw=11),    # 乐乐 tall & thin
 6:dict(sx=1.12,sy=.9, L=57,lw=18.5,aw=12.5),  # 小雪 short & round (puffy coat)
}
def P_(n):
    P=dict(KP[n]); P['H']=ANK-P['L']; P['N']=P['H']-54*P['sy']; return P

def f(v): return f'{v:.1f}'.rstrip('0').rstrip('.')
def pt(p): return f'{f(p[0])} {f(p[1])}'
def M(P,x,y,bx=0): return (100+bx+(x-100)*P['sx'], P['H']+(y-152)*P['sy'])
def rot(p,a,c):
    r=math.radians(a); x,y=p[0]-c[0],p[1]-c[1]
    return (c[0]+x*math.cos(r)-y*math.sin(r), c[1]+x*math.sin(r)+y*math.cos(r))
def add(p,dx,dy): return (p[0]+dx,p[1]+dy)

def path(pts,smooth=True):
    if len(pts)==2: return f'M{pt(pts[0])} L{pt(pts[1])}'
    if len(pts)==3 and smooth:
        s,e,h=pts; c=(2*e[0]-(s[0]+h[0])/2, 2*e[1]-(s[1]+h[1])/2)
        return f'M{pt(s)} Q{pt(c)} {pt(h)}'
    return 'M'+' L'.join(pt(p) for p in pts)
def limb(pts,w,cls,smooth=True):
    d=path(pts,smooth)
    return f'<path d="{d}" class="lo" style="stroke-width:{f(w+7)}"/><path d="{d}" class="lf {cls}" style="stroke-width:{f(w)}"/>'
def hand(p,open_=False,a=0):
    if open_: return f'<use href="#handO" transform="translate({pt(p)}) rotate({f(a)})"/>'
    return f'<use href="#hand" x="{f(p[0])}" y="{f(p[1])}"/>'
def shoeF(x,a=0,y=233,flip=False):
    sc=' scale(-1 1)' if flip else ''
    return f'<use href="#shF" transform="translate({f(x)} {f(y)}){sc} rotate({f(a)})"/>'
def shoeS(p,a=0): return f'<use href="#shS" transform="translate({pt(p)}) rotate({f(a)})"/>'
def bk(s): return f'<g class="bk">{s}</g>'

def torsoF(P,n,bx=0):
    return (f'<g transform="translate({f(100+bx)} {f(P["H"])}) scale({P["sx"]} {P["sy"]}) translate(-100 -152)">'
            f'<use href="#tF" class="o ft"/><use href="#tF" fill="url(#sh)"/><use href="#gF{n}"/></g>')
def torsoS(P,n,a=0):
    return (f'<g transform="rotate({f(a)} 100 {f(P["H"])}) translate(100 {f(P["H"])}) scale({P["sx"]} {P["sy"]}) translate(-100 -152)">'
            f'<use href="#tS" class="o ft"/><use href="#tS" fill="url(#sh)"/><use href="#gS{n}"/></g>')

def head_tr(cx,chin,tilt=0,hs=HS):
    t=f'translate({f(cx)} {f(chin)})'
    if tilt: t+=f' rotate({f(tilt)})'
    return t+f' scale({hs}) translate(-100 -100)'
def front_head(n,face,tr=""):
    return f'<g{(" transform=%s"%chr(34)+tr+chr(34)) if tr else ""}><use href="#hbF{n}"/><use href="#headF"/><use href="#fF-{face}"/><use href="#hfF{n}"/></g>'
def side_head(n,face,tr=""):
    return f'<g{(" transform=%s"%chr(34)+tr+chr(34)) if tr else ""}><use href="#hbS{n}"/><use href="#headS"/><use href="#fS-{face}"/><use href="#hfS{n}"/></g>'

def shadow(cx=100,sx=1,op=1):
    return f'<use href="#gshadow" transform="translate({f(cx)} 0) scale({sx} 1) translate(-100 0)" opacity="{op}"/>'

# ---------------- front poses ----------------
def shoulders(P,bx=0,dy=0):
    return add(M(P,79,106,bx),0,dy), add(M(P,121,106,bx),0,dy)
def hipsF(P,bx=0):
    return M(P,88,147,bx), M(P,112,147,bx)

def f_stand(n,P):
    bx=-2
    SL,SR=shoulders(P,bx); hL,hR=hipsF(P,bx)
    lw,aw=P['lw'],P['aw']; chin=P['N']+3
    g=[shadow()]
    g.append(limb([hL,(84,ANK)],lw,'sb'))
    g.append(limb([hR,(hR[0]+8,(hR[1]+ANK)/2+2),(118,ANK)],lw,'sb'))
    g.append(shoeF(83,-9)); g.append(shoeF(119,-9,flip=True))
    g.append(torsoF(P,n,bx))
    g.append(front_head(n,'n',head_tr(100+bx,chin,-2)))
    hl=(SL[0]-15,SL[1]+45); hr=(SR[0]+15,SR[1]+45)
    g.append(limb([SL,(SL[0]-15,SL[1]+21),hl],aw,'st')); g.append(hand(hl))
    g.append(limb([SR,(SR[0]+14,SR[1]+21),hr],aw,'st')); g.append(hand(hr))
    return g

def f_happy(n,P):
    lift=-10
    SL,SR=shoulders(P,0,-4); hL,hR=hipsF(P)
    lw,aw=P['lw'],P['aw']; chin=P['N']+3
    g=[shadow(100,.8,.7),f'<g transform="translate(0 {lift})">']
    g.append(limb([hL,(hL[0]-5,(hL[1]+ANK)/2),(80,ANK-3)],lw,'sb'))
    g.append(limb([hR,(hR[0]+5,(hR[1]+ANK)/2),(120,ANK-3)],lw,'sb'))
    g.append(shoeF(78,-14,ANK+3)); g.append(shoeF(122,-14,ANK+3,flip=True))
    g.append(torsoF(P,n))
    g.append(front_head(n,'h',head_tr(100,chin,0)))
    eL=(SL[0]-20,SL[1]-24); eR=(SR[0]+20,SR[1]-24)
    hl=(SL[0]-36,SL[1]-62); hr=(SR[0]+36,SR[1]-62)
    g.append(limb([SL,eL,hl],aw,'st')); g.append(hand(hl,True,-22))
    g.append(limb([SR,eR,hr],aw,'st')); g.append(hand(hr,True,22))
    g.append('</g>')
    return g

def f_wave(n,P):
    bx=-1
    SL,SR=shoulders(P,bx); hL,hR=hipsF(P,bx)
    lw,aw=P['lw'],P['aw']; chin=P['N']+3
    g=[shadow()]
    g.append(limb([hL,(85,ANK)],lw,'sb')); g.append(limb([hR,(116,ANK)],lw,'sb'))
    g.append(shoeF(84,-8)); g.append(shoeF(117,-8,flip=True))
    g.append(torsoF(P,n,bx))
    g.append(front_head(n,'h',head_tr(100+bx,chin,-5)))
    hl=(SL[0]-12,SL[1]+45)
    g.append(limb([SL,(SL[0]-13,SL[1]+21),hl],aw,'st')); g.append(hand(hl))
    SR2=add(SR,1,-3)
    e=(SR2[0]+30,SR2[1]-14); h=(SR2[0]+44,SR2[1]-60)
    g.append(limb([SR2,e,h],aw,'st',smooth=False)); g.append(hand(h,True,14))
    hx,hy=h
    g.append(f'<path d="M{f(hx+15)} {f(hy-20)} Q{f(hx+25)} {f(hy-8)} {f(hx+19)} {f(hy+8)} M{f(hx+22)} {f(hy-30)} Q{f(hx+36)} {f(hy-12)} {f(hx+28)} {f(hy+12)}" class="i" style="stroke-width:2.8"/>')
    g.append(f'<path d="M{f(hx-14)} {f(hy-22)} Q{f(hx-20)} {f(hy-10)} {f(hx-17)} {f(hy+2)}" class="i" style="stroke-width:2.8"/>')
    return g

def f_sad(n,P):
    lw,aw=P['lw'],P['aw']; chin=P['N']+3
    g=[shadow()]
    variant={1:'rub1',2:'clasp',3:'behind',4:'rub2',5:'slump',6:'hug'}[n]
    bx=0
    SL,SR=shoulders(P,bx,2 if variant=='slump' else 0); hL,hR=hipsF(P)
    head=lambda tilt,dy=5,dx=0: front_head(n,'s',head_tr(100+dx,chin+dy,tilt))
    eyeL=(100-16*HS,chin+5-28*HS+2); eyeR=(100+16*HS,chin+5-28*HS+2)
    if variant=='behind':      # toe-tap: right foot crossed in, on tiptoe
        g.append(limb([hL,(90,ANK)],lw,'sb'))
        g.append(limb([hR,(hR[0]+6,ANK-36),(121,ANK-9)],lw,'sb'))
        g.append(shoeF(90,8)); g.append(f'<use href="#shF" transform="translate(124 {ANK-2}) rotate(28)"/>')
        g.append(f'<path d="M136 {ANK+8} l5 -3 M138 {ANK+13} l6 0" class="i" style="stroke-width:2.2;opacity:.6"/>')
    elif variant=='clasp' or variant=='rub2':   # pigeon-toed
        g.append(limb([hL,(93,ANK)],lw,'sb')); g.append(limb([hR,(107,ANK)],lw,'sb'))
        g.append(shoeF(92,10)); g.append(shoeF(108,10,flip=True))
    elif variant=='hug':
        g.append(limb([hL,(91,ANK)],lw,'sb')); g.append(limb([hR,(hR[0]-2,ANK-30),(110,ANK)],lw,'sb'))
        g.append(shoeF(90,6)); g.append(shoeF(111,12,flip=True))
    else:
        g.append(limb([hL,(89,ANK)],lw,'sb')); g.append(limb([hR,(111,ANK)],lw,'sb'))
        g.append(shoeF(88,4)); g.append(shoeF(112,4,flip=True))
    if variant=='behind':
        for S,sg in ((SL,-1),(SR,1)):
            g.append(limb([S,(S[0]+sg*6,S[1]+26),(S[0]-sg*8,S[1]+40)],aw,'st'))
    g.append(torsoF(P,n,bx))
    if variant=='rub1':
        g.append(head(-8,6))
        hl=(SL[0]-9,SL[1]+44)
        g.append(limb([SL,(SL[0]-11,SL[1]+21),hl],aw,'st')); g.append(hand(hl))
        h=(eyeR[0]+3,eyeR[1]+3)
        g.append(limb([SR,(SR[0]+14,SR[1]+8),h],aw,'st')); g.append(hand(h))
    elif variant=='rub2':
        g.append(head(0,7))
        for S,e,sg in ((SL,eyeL,-1),(SR,eyeR,1)):
            h=(e[0]-sg*1,e[1]+4)
            g.append(limb([S,(S[0]+sg*15,S[1]+6),h],aw,'st')); g.append(hand(h))
    elif variant=='clasp':
        g.append(head(-5,5))
        for S,sg in ((SL,-1),(SR,1)):
            h=(100+sg*6,P['H']-2)
            g.append(limb([S,(S[0]+sg*5,S[1]+25),h],aw,'st'))
        g.append(hand((94,P['H']-2))); g.append(hand((106,P['H']-2)))
    elif variant=='behind':
        g.append(head(6,5))
    elif variant=='slump':
        g.append(head(0,9))
        for S,sg in ((SL,-1),(SR,1)):
            h=(S[0]+sg*3,S[1]+47)
            g.append(limb([S,(S[0]+sg*5,S[1]+24),h],aw,'st')); g.append(hand(h))
    elif variant=='hug':
        g.append(head(-6,6))
        g.append(limb([SL,(SL[0]-6,SL[1]+20),(SR[0]-4,SR[1]+20)],aw,'st')); g.append(hand((SR[0]-2,SR[1]+19)))
        g.append(limb([SR,(SR[0]+6,SR[1]+30),(SL[0]+4,SL[1]+30)],aw,'st')); g.append(hand((SL[0]+2,SL[1]+29)))
    return g

# ---------------- side poses (facing right) ----------------
def side_parts(P,a):
    H=P['H']; c=(100,H)
    S=rot(M(P,103,107),a,c)
    neck=rot((100,P['N']),a,c)
    hb=rot(M(P,99,148),a,c); hfr=rot(M(P,104,148),a,c)
    return S,neck,hb,hfr

def s_walk(n,P):
    a=5; dy=2
    S,neck,hf,hn=side_parts(P,a)
    lw,aw=P['lw'],P['aw']
    g=[shadow(),f'<g transform="translate(0 {dy})">']
    Sf=add(S,-3,0)
    g.append(bk(limb([hf,(hf[0]-10,hf[1]+34),(76,ANK-6-dy)],lw,'sb')+shoeS((74,233-6-dy),24)
              +limb([Sf,(Sf[0]+14,Sf[1]+20),(Sf[0]+27,Sf[1]+31)],aw,'st')+hand((Sf[0]+29,Sf[1]+33))))
    g.append(limb([hn,(hn[0]+12,hn[1]+30),(124,ANK-dy)],lw,'sb')); g.append(shoeS((126,233-dy),-12))
    g.append(torsoS(P,n,a))
    g.append(side_head(n,'n',head_tr(neck[0]+3,neck[1]+3,2)))
    g.append(limb([S,(S[0]-9,S[1]+21),(S[0]-19,S[1]+36)],aw,'st')); g.append(hand((S[0]-21,S[1]+38)))
    g.append('</g>')
    return g

def s_run(n,P):
    a=14
    S,neck,hf,hn=side_parts(P,a)
    lw,aw=P['lw'],P['aw']; L=P['L']
    g=[shadow(98,.82,.75),'<g transform="translate(-4 -8)">']
    Sf=add(S,-3,1)
    kf=(hf[0]+30,hf[1]+L*.36); af=(kf[0]+6,kf[1]+L*.52)
    g.append(bk(limb([hf,kf,af],lw,'sb',False)+shoeS((af[0]+3,af[1]+5),-14)
              +limb([Sf,(Sf[0]-17,Sf[1]+17),(Sf[0]-31,Sf[1]+4)],aw,'st',False)+hand((Sf[0]-34,Sf[1]+1))))
    kn=(hn[0]-10,hn[1]+L*.48); an=(kn[0]-32,kn[1]-10)
    g.append(limb([hn,kn,an],lw,'sb',False)); g.append(shoeS((an[0]-5,an[1]-1),112))
    g.append(torsoS(P,n,a))
    g.append(side_head(n,'h',head_tr(neck[0]+3,neck[1]+3,8)))
    e=(S[0]+12,S[1]+24); h=(S[0]+32,S[1]+10)
    g.append(limb([S,e,h],aw,'st',False)); g.append(hand(h))
    g.append(f'<path d="M24 {f(P["H"]-40)} L44 {f(P["H"]-40)} M16 {f(P["H"]-26)} L40 {f(P["H"]-26)} M26 {f(P["H"]-12)} L42 {f(P["H"]-12)}" class="i" style="stroke-width:2.6;opacity:.45"/>')
    g.append('</g>')
    return g

def s_jump(n,P):
    a=6; up=-26
    S,neck,hf,hn=side_parts(P,a)
    lw,aw=P['lw'],P['aw']; L=P['L']
    g=[shadow(103,.62,.55),f'<g transform="translate(0 {up})">']
    Sf=add(S,-3,1)
    kf=(hf[0]+28,hf[1]+L*.2); af=(kf[0]-2,kf[1]+L*.48)
    g.append(bk(limb([hf,kf,af],lw,'sb',False)+shoeS((af[0]+4,af[1]+5),18)
              +limb([Sf,(Sf[0]-15,Sf[1]+20),(Sf[0]-30,Sf[1]+28)],aw,'st')+hand((Sf[0]-33,Sf[1]+29))))
    kn=(hn[0]-8,hn[1]+L*.46); an=(kn[0]-20,kn[1]+L*.34)
    g.append(limb([hn,kn,an],lw,'sb',False)); g.append(shoeS((an[0]+1,an[1]+5),48))
    g.append(torsoS(P,n,a))
    g.append(side_head(n,'x',head_tr(neck[0]+3,neck[1]+3,-7)))
    e=(S[0]+30,S[1]-1); h=(S[0]+58,S[1]-20)
    g.append(limb([S,e,h],aw,'st',False)); g.append(hand(h,True,22))
    g.append('</g>')
    return g

def cell(n,i):
    P=P_(n)
    fn=[f_stand,s_walk,s_run,s_jump,f_happy,f_sad,f_wave][i]
    return "\n".join(fn(n,P))

DESIGN='/Users/jack/Library/Application Support/Claude/scratch-workspaces/657aaa7f-a307-494b-aca7-3fd9f7ef74df/f90bfe8a-ee80-424f-b48d-c103e4b563fa/scratch-2026-11-27-4463fd/design/'
if __name__=="__main__":
    base=open('svg.css').read()
    defs=''.join(open(f).read() for f in ('p1_defs_base.html','p2_kids.html'))
    body=''
    for n in range(1,7):
        body+=f'<svg class="cs k{n}" viewBox="0 -30 1400 280" style="width:100%;display:block;background:#FFF8EC">'
        for i in range(7): body+=f'<g transform="translate({i*200} 0)">{cell(n,i)}</g>'
        body+='<line x1="0" x2="1400" y1="241" y2="241" stroke="#c00" stroke-width=".5"/></svg>'
    open(DESIGN+'pk.html','w').write('<!doctype html><meta charset=utf-8><style>'+base+'</style><body style="margin:0">'+defs+body)
    big=''
    for n in range(1,7):
        for i in range(7):
            big+=f'<svg class="cs k{n}" id="c{n}{i}" viewBox="0 -30 200 280" style="width:390px;display:inline-block;background:#FFF8EC;margin:2px">{cell(n,i)}<line x1="0" x2="200" y1="241" y2="241" stroke="#c00" stroke-width=".4"/></svg>'
    open(DESIGN+'pkb.html','w').write('<!doctype html><meta charset=utf-8><style>'+base+'</style><body style="margin:0;width:800px">'+defs+big+'<script>const h=location.hash.slice(1).split("/");const ids=h[0]?h[0].split(","):null;const w=h[1]||"262";document.querySelectorAll("svg[id^=c]").forEach(s=>{s.style.width=w+"px";if(ids&&!ids.includes(s.id.slice(1)))s.style.display="none"});</script>')
