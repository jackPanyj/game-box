Q=['cat','bear','rab','dog','fox','mou']
SC={'cat':1,'bear':1.06,'rab':.98,'dog':1.03,'fox':1,'mou':.8}
def sc(s,cx=120,gy=194):
    k=SC.get(s,1)
    return f'translate({cx} {gy}) scale({k}) translate({-cx} {-gy})'
def front(s,pose):
    if s in Q:
        feet={'s':'ftS','h':'ftH','d':'ftD'}[pose]; arms={'s':'aaS','h':'aaH','d':'aaD'}[pose]
        face={'s':'afn','h':'afh','d':'afs'}[pose]
        ht='' if pose!='d' else ' transform="translate(0 4) rotate(-4 100 92)"'
        up='translate(0 -8)' if pose=='h' else ''
        inner=f'<use href="#atF-{s}"/><use href="#{feet}"/><use href="#abB"/><g{ht}><use href="#ahF-{s}"/><use href="#{face}"/></g><use href="#{arms}"/>'
        return f'<use href="#gsh2"/><g transform="{up}">{inner}</g>'
    pre={'chk':'chF','frg':'fgF','m1':'m1F','m2':'m2F'}[s]
    up='translate(0 -8)' if pose=='h' else ''
    return f'<use href="#gsh2"/><g transform="{up}"><use href="#{pre}-{pose}"/></g>'
def side(s,gait):
    if s=='rab':
        return f'<use href="#gshS"/><g transform="{sc(s)}"><use href="#rb-{gait}"/></g>'
    if s in Q:
        legs='qw-l' if gait=='w' else 'qr-l'
        bt='' if gait=='w' else ' transform="translate(0 -12) rotate(-5 100 128)"'
        return f'<use href="#gshS"/><g transform="{sc(s)}"><use href="#{legs}"/><g{bt}><use href="#atS-{s}"/><use href="#qBody"/><use href="#ahS-{s}"/></g></g>'
    pre={'chk':'chS','frg':'fgS','m1':'m1S','m2':'m2S'}[s]
    return f'<use href="#gshS"/><use href="#{pre}-{gait}"/>'
def row(s,cw=240):
    cells=[('front','s'),('side','w'),('side','r'),('front','h'),('front','d')]
    out=f'<svg class="cs a-{s}" viewBox="0 0 {cw*5} 206" style="width:100%;display:block" role="img" aria-label="{s}">'
    for i,(v,p) in enumerate(cells):
        inner=front(s,p) if v=='front' else side(s,p)
        tx=i*cw+(20 if v=='front' else 0)
        out+=f'<g transform="translate({tx} 0)">{inner}</g>'
    return out+'</svg>'
if __name__=="__main__":
    base=open('p1_defs_base.html').read()+open('p3_animals.html').read()+open('p4_side.html').read()
    body="".join(f'<div style="background:#dff2c8;width:1200px">{row(s)}</div>' for s in Q+['chk','frg','m1','m2'])
    open('prev_an.html','w').write('<!doctype html><meta charset=utf-8><body style="margin:0;width:1200px">'+base+body)
