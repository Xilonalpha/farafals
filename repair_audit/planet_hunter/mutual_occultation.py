"""Research fixture: angular union quadrature of opaque circular silhouettes."""
from functools import lru_cache
import math
import numpy as np


@lru_cache(maxsize=32)
def gauss(n):
    return np.polynomial.legendre.leggauss(n)


def blocked_angle(r, disks):
    arcs = []
    for x, y, radius in disks:
        d = math.hypot(x, y)
        if r + d <= radius:
            return 2*math.pi
        if d == 0 or r == 0 or abs(r-d) >= radius:
            continue
        half = math.acos(np.clip((r*r+d*d-radius*radius)/(2*r*d), -1, 1))
        phi = math.atan2(y,x) % (2*math.pi)
        a,b = phi-half,phi+half
        if a < 0:
            arcs.extend(((0,b),(2*math.pi+a,2*math.pi)))
        elif b > 2*math.pi:
            arcs.extend(((a,2*math.pi),(0,b-2*math.pi)))
        else:
            arcs.append((a,b))
    end = total = 0.
    for a,b in sorted(arcs):
        if b > end:
            total += b-max(a,end)
            end=b
    return total


def lost_flux(disks, u1=.3, u2=.2, nr=48):
    if not (math.isfinite(u1) and math.isfinite(u2) and u1>=0 and u1+u2<=1 and u1+2*u2>=0):
        raise ValueError("Nonphysical quadratic intensity")
    disks = tuple(disks)
    if any(not all(map(math.isfinite,p)) or p[2]<=0 for p in disks):
        raise ValueError("Invalid projected silhouette")
    disks = [p for p in disks if math.hypot(*p[:2])-p[2]<1]
    if not disks:
        return 0.
    knots = {0.,1.}
    def add(radius):
        if 0 < radius < 1:
            knots.add(radius)
    for i,(x,y,a) in enumerate(disks):
        d=math.hypot(x,y)
        add(abs(d-a))
        add(d+a)
        for qx,qy,b in disks[:i]:
            dx,dy=qx-x,qy-y
            d=math.hypot(dx,dy)
            if not abs(a-b)<d<a+b:
                continue
            l=(a*a-b*b+d*d)/(2*d)
            h=math.sqrt(max(0.,a*a-l*l))
            for sign in (-1,1):
                add(math.hypot(x+(l*dx-sign*h*dy)/d,y+(l*dy+sign*h*dx)/d))
    nodes, weights=gauss(nr)
    total=0.
    for a,b in zip(sorted(knots),sorted(knots)[1:]):
        if not any(abs((a+b)/2-math.hypot(x,y))<p for x,y,p in disks):
            continue
        half=(b-a)/2
        # r=(a+b)/2 + half sin(pi*x/2) smooths square-root tangencies.
        theta=nodes*math.pi/2
        rr=(a+b)/2+half*np.sin(theta)
        z=1-np.sqrt(np.maximum(0.,1-rr*rr))
        jacobian=half*np.pi/2*np.cos(theta)
        total+=sum(weights*rr*jacobian*(1-u1*z-u2*z*z)*
            [blocked_angle(r,disks) for r in rr])
    return total/(math.pi*(1-u1/3-u2/6))


def exposure_average(frame, duration, trajectories, nr=48, nt=12):
    nodes,weights=gauss(nt)
    return sum(w*lost_flux([f(frame+x*duration/2) for f in trajectories],nr=nr) for x,w in zip(nodes,weights))/2


def self_test():
    zero=(0.,0.,.04)
    hidden=(.02,0.,.01)
    assert abs(lost_flux([zero],0,0)-.04**2)<1e-12
    assert abs(lost_flux([zero,hidden])-lost_flux([zero]))<1e-12
    disjoint=(.12,0.,.01)
    assert abs(lost_flux([zero,disjoint])-lost_flux([zero])-lost_flux([disjoint]))<1e-11
    p=(.045,0.,.03)
    a,b,d=.04,.03,.045
    u=math.acos((d*d+a*a-b*b)/(2*d*a))
    v=math.acos((d*d+b*b-a*a)/(2*d*b))
    area=a*a*u+b*b*v-.5*math.sqrt((-d+a+b)*(d+a-b)*(d-a+b)*(d+a+b))
    assert abs(lost_flux([zero,p],0,0)-(a*a+b*b-area/math.pi))<1e-11
    assert abs(lost_flux([(0.,0.,2.)])-1.)<2e-8
    assert lost_flux([(1.2,0.,.02)])==0.
    print("OCCULTATION_ANALYTIC_CONTROLS_PASS 6")


if __name__=="__main__":
    self_test()
