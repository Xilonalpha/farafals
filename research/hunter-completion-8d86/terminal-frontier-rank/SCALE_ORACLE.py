"""Independent direct NumPy oracle for fixed 137-step anchors of abstract 10,000 rows.
No astronomy input, no probabilities, no alternate algorithm selection."""
import numpy as np
import sys
n=10_000
pts=[]; owners=[]; starts=[]
for l in range(2):
    v=[]; o=[]; start=[0]
    for i in range(n):
        if (i*3+l)%19!=0:
            for j in range(1+(i+l)%4):
                v.append([((i+1)*(d+13)*(d+7)+(j+1)*(i%37+11)*(d+3)+l*103)%257 for d in range(6)])
                o.append(i)
        start.append(len(v))
    pts.append(np.asarray(v,dtype=np.int16)); owners.append(np.asarray(o)); starts.append(start)
lines=[x.split('\t') for x in open(sys.argv[1]) if x.startswith('CHECK\t')]
assert [int(x[1]) for x in lines]==list(range(0,n,137))
for _,i,minima,rank in lines:
    i=int(i); best=n
    for l in range(2):
        for x in pts[l][starts[l][i]:starts[l][i+1]]:
            hit=np.all(pts[l]>=x,axis=1)
            best=min(best,len(np.unique(owners[l][hit])))
    assert best==int(minima),(i,best,minima)
print(f"Exact direct row-count oracle: {len(lines)}/{len(lines)} large-workload anchors; {sum(len(x) for x in pts)} vectors; not astronomy")
