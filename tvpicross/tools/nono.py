from functools import lru_cache
def clue(line):
    r=[];c=0
    for v in line:
        if v: c+=1
        elif c: r.append(c);c=0
    if c: r.append(c)
    return r
def solve_line(cl, known):
    n=len(known)
    # possible fill / empty per cell via DP
    canF=[False]*n; canE=[False]*n
    k=len(cl)
    from functools import lru_cache
    @lru_cache(None)
    def ok(i,j):
        # can place clues j.. starting at position >= i (cells i..n-1)
        if j==k:
            return all(known[t]!=1 for t in range(i,n))
        res=False
        L=cl[j]
        # option: cell i empty
        if i<n and known[i]!=1 and ok(i+1,j): res=True
        # option: block starts at i
        if i+L<=n and all(known[t]!=0 for t in range(i,i+L)):
            if i+L==n:
                if j==k-1: res=True
            elif known[i+L]!=1 and ok(i+L+1,j+1): res=True
        return res
    # forward marking
    import sys
    sys.setrecursionlimit(10000)
    def mark(i,j):
        pass
    # brute alternative: enumerate placements recursively with memo, collect cell possibilities
    memo={}
    def walk(i,j):
        if (i,j) in memo: return
        memo[(i,j)]=1
        if j==k:
            for t in range(i,n): canE[t]=True
            return
        L=cl[j]
        if i<n and known[i]!=1 and ok(i+1,j):
            canE[i]=True; walk(i+1,j)
        if i+L<=n and all(known[t]!=0 for t in range(i,i+L)):
            if i+L==n and j==k-1:
                for t in range(i,i+L): canF[t]=True
                walk(n,j+1)
            elif i+L<n and known[i+L]!=1 and ok(i+L+1,j+1):
                for t in range(i,i+L): canF[t]=True
                canE[i+L]=True
                walk(i+L+1,j+1)
    if not ok(0,0): return None
    walk(0,0)
    out=[]
    for t in range(n):
        if canF[t] and not canE[t]: out.append(1)
        elif canE[t] and not canF[t]: out.append(0)
        else: out.append(-1)
    return out
def solve(rows_cl, cols_cl, R, C):
    g=[[-1]*C for _ in range(R)]
    changed=True
    while changed:
        changed=False
        for r in range(R):
            res=solve_line(tuple(rows_cl[r]), tuple(g[r]))
            if res is None: return None
            for c in range(C):
                if g[r][c]==-1 and res[c]!=-1: g[r][c]=res[c]; changed=True
        for c in range(C):
            col=tuple(g[r][c] for r in range(R))
            res=solve_line(tuple(cols_cl[c]), col)
            if res is None: return None
            for r in range(R):
                if g[r][c]==-1 and res[r]!=-1: g[r][c]=res[r]; changed=True
    return g
def check(pic):
    R=len(pic);C=len(pic[0])
    assert all(len(x)==C for x in pic), pic
    m=[[ch!='.' for ch in row] for row in pic]
    rc=[clue(row) for row in m]
    cc=[clue([m[r][c] for r in range(R)]) for c in range(C)]
    g=solve(rc,cc,R,C)
    unk=sum(row.count(-1) for row in g)
    return unk,g
