"""Independent weighted two-mean contrast, direct sample membership, no BLS engine import."""
import math
import pathlib
import sys
shape=(0,.25,65/256,.5,.75,.875)
rows=[(k+ph, -.02 if ph in (.25,65/256) else 0., 1/.01**2) for k in range(4) for ph in shape]
def direct(period):
    bins=[int((t/period-math.floor(t/period))*256) for t,f,w in rows]
    best=(0.,None,None)
    for start in range(256):
        for width in range(1,26):
            positions={(start+j)%256 for j in range(width)}
            inside=[r for r,b in zip(rows,bins) if b in positions]
            outside=[r for r,b in zip(rows,bins) if b not in positions]
            if len(inside)<4 or len(outside)<5: continue
            wi=sum(r[2] for r in inside); wo=sum(r[2] for r in outside)
            mi=sum(r[1]*r[2] for r in inside)/wi
            mo=sum(r[1]*r[2] for r in outside)/wo
            if mo<=mi: continue
            frac=wi/(wi+wo)
            score=(mo-mi)*math.sqrt(frac*(1-frac))
            if score>best[0]: best=(score,start,width)
    return best
n=len(rows)
r=8/n
sr=.02*math.sqrt(r*(1-r))
gain=(n/(.01**2))*sr**2/2
fixed=direct(1.)
other=direct(.9)
assert fixed[1:]==(41,25) and abs(fixed[0]-sr)<=1e-12 and fixed[0]>other[0]
epoch=(fixed[1]+fixed[2]/2)/256
duration=24*fixed[2]/256
pathlib.Path(sys.argv[1]).write_text(f"SR={sr:.17g}\nGAIN={gain:.17g}\nEPOCH={epoch:.17g}\nDURATION={duration:.17g}\n")
