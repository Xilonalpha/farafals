import math, random
r=random.Random(106)
def v(a,b):
 a,b=map(math.radians,(a,b)); return (math.cos(b)*math.cos(a),math.cos(b)*math.sin(a),math.sin(b))
for i in range(10000):
 a,b,c,d=r.uniform(0,360),r.uniform(-90,90),r.uniform(0,360),r.uniform(-90,90)
 x,y=v(a,b),v(c,d)
 ref=2*math.atan2(math.dist(x,y),math.sqrt(sum((u+w)**2 for u,w in zip(x,y))))
 b,d=map(math.radians,(b,d)); h=math.sin((d-b)/2)**2+math.cos(b)*math.cos(d)*math.sin(math.radians(c-a)/2)**2
 got=2*math.asin(math.sqrt(max(0,min(1,h))))
 assert abs(got-ref)<1e-10
print('10000 independent spherical geometry comparisons passed (Python)')
