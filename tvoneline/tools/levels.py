import random, math
from oneline import verify, segx
L=[]
def hand(V,E): L.append((V,E))
# 1 三角形
hand([(1,0),(2,1.6),(0,1.6)],[(0,1),(1,2),(2,0)])
# 2 正方形 + 一条对角线
hand([(0,0),(2,0),(2,2),(0,2)],[(0,1),(1,2),(2,3),(3,0),(0,2)])
# 3 小房子
hand([(1,0),(2,1),(2,2.4),(0,2.4),(0,1)],[(0,1),(1,2),(2,3),(3,4),(4,0),(4,1)])
# 4 蝴蝶结（两个三角形）
hand([(0,0),(0,2),(1.5,1),(3,0),(3,2)],[(0,1),(1,2),(2,0),(2,3),(3,4),(4,2)])
# 5 信封小屋（中间有一个点）
hand([(1,0),(2,1),(2,2.6),(0,2.6),(0,1),(1,1.8)],[(0,1),(1,2),(2,3),(3,4),(4,0),(4,1),(5,1),(5,2),(5,3),(5,4)])
# 6 钻石
hand([(1.5,0),(3,1),(1.5,2.6),(0,1),(1.5,1)],[(0,1),(1,2),(2,3),(3,0),(3,4),(4,1)])
# 7 两个方块
hand([(0,0),(1.5,0),(3,0),(3,1.5),(1.5,1.5),(0,1.5)],[(0,1),(1,2),(2,3),(3,4),(4,5),(5,0),(1,4)])
# 8 小鱼
hand([(0,0.3),(0.8,1.1),(0,1.9),(1.8,0.2),(3.2,1.1),(1.8,2.0),(1.8,1.1)],[(0,1),(1,2),(2,0),(1,3),(3,4),(4,5),(5,1),(1,6),(6,4)])

def gen(cols,rows,length,closed,seed):
    rnd=random.Random(seed)
    for attempt in range(20000):
        pts=[(x,y) for y in range(rows) for x in range(cols)]
        idx={p:i for i,p in enumerate(pts)}
        cand=set()
        for (x,y) in pts:
            for dx,dy in ((1,0),(0,1),(1,1),(1,-1)):
                q=(x+dx,y+dy)
                if q in idx: cand.add(tuple(sorted((idx[(x,y)],idx[q]))))
        used=set(); diag_cells=set()
        cur=rnd.randrange(len(pts)); start=cur
        for step in range(length):
            opts=[]
            for e in cand:
                if e in used or cur not in e: continue
                a,b=e; pa,pb=pts[a],pts[b]
                if pa[0]!=pb[0] and pa[1]!=pb[1]:
                    cell=(min(pa[0],pb[0]),min(pa[1],pb[1]))
                    if cell in diag_cells: continue
                opts.append(e)
            if not opts: break
            # 偏好直线，少一些斜线
            w=[1.0 if (pts[e[0]][0]==pts[e[1]][0] or pts[e[0]][1]==pts[e[1]][1]) else 0.45 for e in opts]
            e=rnd.choices(opts,w)[0]
            used.add(e)
            pa,pb=pts[e[0]],pts[e[1]]
            if pa[0]!=pb[0] and pa[1]!=pb[1]: diag_cells.add((min(pa[0],pb[0]),min(pa[1],pb[1])))
            cur=e[1] if e[0]==cur else e[0]
        if len(used)!=length: continue
        if closed != (cur==start): continue
        vs=sorted({v for e in used for v in e})
        if len(vs) < max(4, length*0.55): continue
        deg={v:0 for v in vs}
        for a,b in used: deg[a]+=1; deg[b]+=1
        if sum(1 for v in vs if deg[v]>=3) < 2: continue
        # 用到的格点要铺开：至少用满一行一列的范围
        xs={pts[v][0] for v in vs}; ys={pts[v][1] for v in vs}
        if len(xs)<cols or len(ys)<rows: continue
        rem={v:i for i,v in enumerate(vs)}
        V=[pts[v] for v in vs]; E=[(rem[a],rem[b]) for a,b in sorted(used)]
        try:
            verify(V,E)
        except AssertionError:
            continue
        return V,E
    raise Exception("fail %s"%((cols,rows,length),))
plan=[]
# 9-16: 3x3, 7..11 edges
for i,l in enumerate([7,8,8,9,9,10,10,11]): plan.append((3,3,l,i%3==2))
# 17-26: 4x3, 10..16
for i,l in enumerate([10,11,11,12,12,13,14,14,15,16]): plan.append((4,3,l,i%4==3))
# 27-34: 4x4, 15..21
for i,l in enumerate([15,16,17,17,18,19,20,21]): plan.append((4,4,l,i%4==1))
# 35-40: 5x4, 20..26
for i,l in enumerate([20,21,22,23,25,26]): plan.append((5,4,l,i%3==2))
for k,(c,r,l,cl) in enumerate(plan):
    L.append(gen(c,r,l,cl,1000+k*7))
