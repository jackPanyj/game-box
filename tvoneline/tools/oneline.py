import random, math, itertools
def segx(a,b,c,d):
    def cr(o,p,q): return (p[0]-o[0])*(q[1]-o[1])-(p[1]-o[1])*(q[0]-o[0])
    if len({a,b,c,d})<4: return False
    d1=cr(c,d,a);d2=cr(c,d,b);d3=cr(a,b,c);d4=cr(a,b,d)
    return d1*d2<0 and d3*d4<0
def collinear_overlap(a,b,c,d):
    # c or d lies strictly inside segment ab (vertex on edge)
    def on(p,a,b):
        cr=(b[0]-a[0])*(p[1]-a[1])-(b[1]-a[1])*(p[0]-a[0])
        if abs(cr)>1e-9: return False
        dot=(p[0]-a[0])*(b[0]-a[0])+(p[1]-a[1])*(b[1]-a[1])
        return 0<dot<(b[0]-a[0])**2+(b[1]-a[1])**2
    return False
def verify(V,E):
    n=len(V)
    deg=[0]*n
    for a,b in E: deg[a]+=1; deg[b]+=1
    assert all(d>0 for d in deg), "isolated"
    assert len(set(tuple(sorted(e)) for e in E))==len(E), "dup edge"
    # connectivity
    adj=[[] for _ in range(n)]
    for i,(a,b) in enumerate(E): adj[a].append((b,i)); adj[b].append((a,i))
    seen={0};st=[0]
    while st:
        u=st.pop()
        for v,_ in adj[u]:
            if v not in seen: seen.add(v);st.append(v)
    assert len(seen)==n, "disconnected"
    odd=[i for i in range(n) if deg[i]%2]
    assert len(odd) in (0,2), "odd=%d"%len(odd)
    # no crossings, no vertex lying on another edge
    for i in range(len(E)):
        for j in range(i+1,len(E)):
            assert not segx(V[E[i][0]],V[E[i][1]],V[E[j][0]],V[E[j][1]]), "cross %s %s"%(E[i],E[j])
    for (a,b) in E:
        for p in range(n):
            if p in (a,b): continue
            A,B,P=V[a],V[b],V[p]
            cr=(B[0]-A[0])*(P[1]-A[1])-(B[1]-A[1])*(P[0]-A[0])
            dot=(P[0]-A[0])*(B[0]-A[0])+(P[1]-A[1])*(B[1]-A[1])
            assert not (abs(cr)<1e-9 and 0<dot<(B[0]-A[0])**2+(B[1]-A[1])**2), "vertex on edge"
    # actually find an Euler trail by DFS from an allowed start (independent of parity theorem)
    start=odd[0] if odd else 0
    used=[False]*len(E)
    def dfs(u,k):
        if k==len(E): return True
        for v,i in adj[u]:
            if not used[i]:
                used[i]=True
                if dfs(v,k+1): return True
                used[i]=False
        return False
    assert dfs(start,0), "no trail"
    # and from an even vertex it must be impossible when odd vertices exist
    if odd:
        ev=[i for i in range(n) if deg[i]%2==0]
        if ev:
            used=[False]*len(E)
            assert not dfs(ev[0],0), "even start worked?!"
    return odd
