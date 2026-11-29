from nono import check
from pics import PICS
bad=0
for i,(n,e,p) in enumerate(PICS):
    R=len(p);C=len(p[0])
    if any(len(r)!=C for r in p) or R!=C:
        print(i,n,"SHAPE",R,[len(r) for r in p]);bad+=1;continue
    unk,g=check(p)
    if unk:
        bad+=1
        print(i,n,R,"unknown",unk)
        for r in range(R):
            print("  "+"".join('?' if g[r][c]==-1 else ('#' if g[r][c] else '.') for c in range(C)), "  ", p[r])
print("bad",bad,"total",len(PICS))
