import zipfile,json,math,struct,itertools,re,numpy as np,hashlib,statistics,collections
inputs=json.loads("[{\"sec\":20,\"starsBlob\":\"e1946b6a370d3b0f5274e0e65d76976a1f91fffb\",\"ticBlob\":\"ff9ff334246ccba2de678071cade3112f382ece1\",\"arr\":[{\"ordinal\":0,\"ratio\":1,\"depth\":0.0007658308817799702,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":152.215862360078,\"dec\":69.2765456035794,\"RA_orig\":152.218254863025,\"Dec_orig\":69.2766204033062,\"e_RA_orig\":0.0200730389447851,\"e_Dec_orig\":0.0243740415531188,\"pmRA\":196.631,\"pmDEC\":17.369,\"e_pmRA\":0.0403097,\"e_pmDEC\":0.0468754,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":1,\"ratio\":0.0018814643772112425,\"depth\":0.0007658308817799702,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":152.180820823925,\"dec\":69.2873844706706,\"RA_orig\":152.180874558398,\"Dec_orig\":69.2873771669497,\"e_RA_orig\":0.0683318915447453,\"e_Dec_orig\":0.0971889084622914,\"pmRA\":4.41403,\"pmDEC\":-1.69635,\"e_pmRA\":0.141964,\"e_pmDEC\":0.22344,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":2,\"ratio\":0.0012734327065801508,\"depth\":0.0007658308817799702,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":152.240019664566,\"dec\":69.2925237756147,\"RA_orig\":152.239957207771,\"Dec_orig\":69.2925008900481,\"e_RA_orig\":0.107705675791299,\"e_Dec_orig\":0.134093487762876,\"pmRA\":-5.12931,\"pmDEC\":-5.31536,\"e_pmRA\":0.225503,\"e_pmDEC\":0.290539,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":3,\"ratio\":0.002233448794478506,\"depth\":0.0007658308817799702,\"posGaia\":false,\"pmGaia\":false,\"dr2\":true,\"version\":\"20190415\",\"ra\":152.197008294487,\"dec\":69.3060780106821,\"RA_orig\":152.196978684378,\"Dec_orig\":69.3060349631371,\"e_RA_orig\":0.645715372739006,\"e_Dec_orig\":0.836453335726247,\"pmRA\":-2.43023,\"pmDEC\":-9.99814,\"e_pmRA\":2.22918,\"e_pmDEC\":2.22992,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"hsoy\"},{\"ordinal\":4,\"ratio\":0.001873855078139658,\"depth\":0.0007658308817799702,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":152.257211602521,\"dec\":69.3051229651057,\"RA_orig\":152.257149386181,\"Dec_orig\":69.3051099616501,\"e_RA_orig\":0.0677846193296544,\"e_Dec_orig\":0.089226592908538,\"pmRA\":-5.10659,\"pmDEC\":-3.02016,\"e_pmRA\":0.141621,\"e_pmDEC\":0.199978,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":5,\"ratio\":0.001714020453192347,\"depth\":0.0007658308817799702,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":152.12049403371,\"dec\":69.2593544806756,\"RA_orig\":152.120518316796,\"Dec_orig\":69.2593298148813,\"e_RA_orig\":0.0639634811351197,\"e_Dec_orig\":0.0869263143534673,\"pmRA\":1.99732,\"pmDEC\":-5.72883,\"e_pmRA\":0.128671,\"e_pmDEC\":0.187006,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":6,\"ratio\":0.025166104752630293,\"depth\":0.0007658308817799702,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":152.226446250973,\"dec\":69.3194255083015,\"RA_orig\":152.226417719591,\"Dec_orig\":69.319404398294,\"e_RA_orig\":0.0158704658412027,\"e_Dec_orig\":0.0196283427207439,\"pmRA\":-2.34025,\"pmDEC\":-4.90297,\"e_pmRA\":0.0327973,\"e_pmDEC\":0.0406113,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":7,\"ratio\":0.008562803935607677,\"depth\":0.0007658308817799702,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":152.297644093654,\"dec\":69.2429417613226,\"RA_orig\":152.297362649636,\"Dec_orig\":69.2428636213149,\"e_RA_orig\":0.0255779794826512,\"e_Dec_orig\":0.0305112196817596,\"pmRA\":-23.1667,\"pmDEC\":-18.1487,\"e_pmRA\":0.0529685,\"e_pmDEC\":0.0628345,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":8,\"ratio\":0.006302255413723731,\"depth\":0.0007658308817799702,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":152.290757086309,\"dec\":69.3137403582893,\"RA_orig\":152.290812253896,\"Dec_orig\":69.313722976598,\"e_RA_orig\":0.0299626944401326,\"e_Dec_orig\":0.0356318863195043,\"pmRA\":4.52624,\"pmDEC\":-4.03704,\"e_pmRA\":0.0615426,\"e_pmDEC\":0.0726437,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":9,\"ratio\":0.012453631187296926,\"depth\":0.0007658308817799702,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":152.109136618027,\"dec\":69.2425819035446,\"RA_orig\":152.109010729779,\"Dec_orig\":69.2424874440073,\"e_RA_orig\":0.0424047839681347,\"e_Dec_orig\":0.0500512503370917,\"pmRA\":-10.3625,\"pmDEC\":-21.939,\"e_pmRA\":0.0874163,\"e_pmDEC\":0.102621,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":10,\"ratio\":0.001537503099655766,\"depth\":0.0007658308817799702,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":152.189339137571,\"dec\":69.2263115678621,\"RA_orig\":152.189357071517,\"Dec_orig\":69.2262929637726,\"e_RA_orig\":0.0663135197175026,\"e_Dec_orig\":0.0863848328546618,\"pmRA\":1.47734,\"pmDEC\":-4.32095,\"e_pmRA\":0.135229,\"e_pmDEC\":0.187385,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":11,\"ratio\":0.0037509044401841493,\"depth\":0.0007658308817799702,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":152.168993150481,\"dec\":69.3290418216249,\"RA_orig\":152.169066061821,\"Dec_orig\":69.3290300397026,\"e_RA_orig\":0.0366447588230174,\"e_Dec_orig\":0.0509266519812168,\"pmRA\":5.9778,\"pmDEC\":-2.73645,\"e_pmRA\":0.073904,\"e_pmDEC\":0.110073,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"}]},{\"sec\":25,\"starsBlob\":\"abed11e07365bcaf5a1790c010e1f51cfd1d4b20\",\"ticBlob\":\"44d3b66731b9dd257b9f62ada28f0f2fa7b07546\",\"arr\":[{\"ordinal\":0,\"ratio\":1,\"depth\":0.01865241094334945,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":256.346448270061,\"dec\":33.0124830959209,\"RA_orig\":256.346376012573,\"Dec_orig\":33.0123251289821,\"e_RA_orig\":0.0165856875196394,\"e_Dec_orig\":0.0215501784629518,\"pmRA\":-14.0729,\"pmDEC\":-36.6891,\"e_pmRA\":0.0337627,\"e_pmDEC\":0.0419694,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":1,\"ratio\":0.05433504111190291,\"depth\":0.01865241094334945,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":256.368306326468,\"dec\":33.0258359792011,\"RA_orig\":256.368293059444,\"Dec_orig\":33.0258449725171,\"e_RA_orig\":0.0244893590045294,\"e_Dec_orig\":0.0315256288747706,\"pmRA\":-2.5835,\"pmDEC\":2.08877,\"e_pmRA\":0.0527638,\"e_pmDEC\":0.0650632,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":2,\"ratio\":0.02951481055599244,\"depth\":0.01865241094334945,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":256.31714260437,\"dec\":33.0076388659061,\"RA_orig\":256.317184713074,\"Dec_orig\":33.0076043992948,\"e_RA_orig\":0.0331159610706436,\"e_Dec_orig\":0.0415300227893568,\"pmRA\":8.20156,\"pmDEC\":-8.00515,\"e_pmRA\":0.0707963,\"e_pmDEC\":0.0814359,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":3,\"ratio\":0.06086953723349012,\"depth\":0.01865241094334945,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":256.318495866935,\"dec\":32.999887457926,\"RA_orig\":256.31851697719,\"Dec_orig\":32.9998430078075,\"e_RA_orig\":0.0221670471944481,\"e_Dec_orig\":0.0261652879974793,\"pmRA\":4.11203,\"pmDEC\":-10.3239,\"e_pmRA\":0.0466725,\"e_pmDEC\":0.0505511,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":4,\"ratio\":0.02013167914153851,\"depth\":0.01865241094334945,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":256.316942206772,\"dec\":32.9888595904742,\"RA_orig\":256.316737782102,\"Dec_orig\":32.9887676739178,\"e_RA_orig\":0.0574154089921136,\"e_Dec_orig\":0.0728739030883995,\"pmRA\":-39.8245,\"pmDEC\":-21.3484,\"e_pmRA\":0.126014,\"e_pmDEC\":0.137861,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":5,\"ratio\":0.19278800091059928,\"depth\":0.01865241094334945,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":256.334643234446,\"dec\":32.9790902385434,\"RA_orig\":256.334520394073,\"Dec_orig\":32.9791544753402,\"e_RA_orig\":0.0174269224694333,\"e_Dec_orig\":0.0224417504639548,\"pmRA\":-23.9335,\"pmDEC\":14.9195,\"e_pmRA\":0.0368615,\"e_pmDEC\":0.0414045,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":6,\"ratio\":0.13469764414474167,\"depth\":0.01865241094334945,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":256.332293741207,\"dec\":33.0453623167024,\"RA_orig\":256.332342673038,\"Dec_orig\":33.0453365554103,\"e_RA_orig\":0.0146703850522974,\"e_Dec_orig\":0.0195874260567075,\"pmRA\":9.52643,\"pmDEC\":-5.98327,\"e_pmRA\":0.0301707,\"e_pmDEC\":0.0368569,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":7,\"ratio\":0.025309292209157414,\"depth\":0.01865241094334945,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":256.307566728089,\"dec\":33.0454465179412,\"RA_orig\":256.307558113622,\"Dec_orig\":33.0454713205681,\"e_RA_orig\":0.035707066235371,\"e_Dec_orig\":0.0406780333487061,\"pmRA\":-1.67713,\"pmDEC\":5.76061,\"e_pmRA\":0.0743351,\"e_pmDEC\":0.0785776,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":8,\"ratio\":0.06973968798290296,\"depth\":0.01865241094334945,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":256.324321747282,\"dec\":33.0585856635574,\"RA_orig\":256.32425136661,\"Dec_orig\":33.0585769882271,\"e_RA_orig\":0.0187142262215206,\"e_Dec_orig\":0.0253695178467806,\"pmRA\":-13.7002,\"pmDEC\":-2.01492,\"e_pmRA\":0.0409101,\"e_pmDEC\":0.0471349,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":9,\"ratio\":0.05935263438321437,\"depth\":0.01865241094334945,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":256.330710324773,\"dec\":32.9634910158562,\"RA_orig\":256.330692142878,\"Dec_orig\":32.9634627549246,\"e_RA_orig\":0.0213427419400162,\"e_Dec_orig\":0.0266407825602126,\"pmRA\":-3.54308,\"pmDEC\":-6.56383,\"e_pmRA\":0.0454428,\"e_pmDEC\":0.0493602,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"}]},{\"sec\":17,\"starsBlob\":\"0a5b35798e6dbe531da8e3ff14cd2d17bcc71e8d\",\"ticBlob\":\"51640a6114c2f0db5af115adf7c9a7e065de0961\",\"arr\":[{\"ordinal\":0,\"ratio\":1,\"depth\":0.17538903241431208,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":303.750925530806,\"dec\":76.9050710903732,\"RA_orig\":303.751079697809,\"Dec_orig\":76.9050359578173,\"e_RA_orig\":0.0201967805766854,\"e_Dec_orig\":0.0219297019001495,\"pmRA\":8.11251,\"pmDEC\":-8.15983,\"e_pmRA\":0.0406096,\"e_pmDEC\":0.0401614,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":1,\"ratio\":0.23602608351126014,\"depth\":0.17538903241431208,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":303.828990894942,\"dec\":76.8837711521757,\"RA_orig\":303.829310033307,\"Dec_orig\":76.8837707045427,\"e_RA_orig\":0.016976827715161,\"e_Dec_orig\":0.0182890022364981,\"pmRA\":16.8204,\"pmDEC\":-0.104012,\"e_pmRA\":0.0347843,\"e_pmDEC\":0.0346763,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"},{\"ordinal\":2,\"ratio\":1.675482900853195,\"depth\":0.17538903241431208,\"posGaia\":false,\"pmGaia\":true,\"dr2\":true,\"version\":\"20190415\",\"ra\":303.561118157447,\"dec\":76.9106764243832,\"RA_orig\":303.56134867891,\"Dec_orig\":76.9109048006246,\"e_RA_orig\":0.0179650343472952,\"e_Dec_orig\":0.021169396003085,\"pmRA\":12.1253,\"pmDEC\":53.0422,\"e_pmRA\":0.0358389,\"e_pmDEC\":0.0387549,\"posFlag\":\"tmgaia2\",\"pmFlag\":\"gaia2\"}]}]")
def stats(v):
 v=[x for x in v if x is not None]
 return None if not v else dict(n=len(v),min=min(v),median=statistics.median(v),max=max(v))
def read_images(raw):
 pos=0;out=[]
 while pos<len(raw):
    cards={}
    while True:
        block=raw[pos:pos+2880];assert len(block)==2880;pos+=2880
        done=False
        for i in range(0,2880,80):
            c=block[i:i+80].decode('ascii');k=c[:8].strip()
            if k=='END':done=True;break
            if c[8:10]=='= ':cards[k]=c[10:].split('/')[0].strip()
        if done:break
    assert int(cards['NAXIS'])==2 and int(cards['NAXIS1'])==int(cards['NAXIS2'])==117
    bits=int(cards['BITPIX']);size=117*117*abs(bits)//8
    data=np.frombuffer(raw[pos:pos+size],dtype={-32:'>f4',-64:'>f8'}[bits]).astype(float).reshape(117,117)
    out.append(data);pos+=((size+2879)//2880)*2880
 assert pos==len(raw) and len(out)==2
 return out
# Exact original arithmetic was executed using the three ZIP readbacks.
# Repository mode uses immutable Git objects, without any remote requests.
# Local ZIP mode is the original execution mode.
import sys,subprocess
class GitOriginals:
 def __init__(self,commit,path): self.commit=commit;self.path=path
 def __enter__(self): return self
 def __exit__(self,*args): return False
 def read(self,name):
    assert '/' not in name
    return subprocess.check_output(['git','show',f'{self.commit}:{self.path}/{name}'])
class BlobOriginals:
 def __init__(self,entries): self.entries=entries
 def __enter__(self): return self
 def __exit__(self,*args): return False
 def namelist(self): return list(self.entries)
 def read(self,name):
    gitsha,sha=self.entries[name]
    data=subprocess.check_output(['git','cat-file','blob',gitsha])
    assert hashlib.sha256(data).hexdigest()==sha
    return data
git_mode='--git' in sys.argv
if git_mode:
 a=GitOriginals('6f66aa437eef45ab784267694734e799d630e4f4','research/prf-original-custody-20261225')
 b=GitOriginals('2aede600d688c56f83ddb57af214d9f1753a9741','research/prf-nominal-results-20261225')
 assert hashlib.sha256(a.read('MODEL-CUSTODY.jsonl')).hexdigest()=='91abea625856c1f998e7d988f8bfeaa20e98793795f5560d177fa8fe8d7c2e4c'
 c=BlobOriginals({"MODEL-CUSTODY.jsonl":["b975fef34be581d21121803dd7b0050395356fd6","bc446bdeee76688e37f69c6305360773221274c8bbb0ebdd3b442ae5e9c4be62"],"tess2019107181901-prf-2-1-row0001-col1069.fits":["972007f937c8b822c782bcfe770c4b1bbb3b0ba0","fd24e924030addbcab9d07e566800172d4c73c49e13be1976c111be5827c8e49"],"tess2019107181901-prf-2-1-row0513-col1069.fits":["9d2309b5f75d63a8b14857a5daed277a02f3ca8f","febbc71e061749030515e33295f29e454e302d7745c7aa0b825027d43d706f90"]})
else:
 a='official-s17-s20-s25-prf-calibration-custody.zip';b='public-nominal-prf-geometry-and-model-envelope.zip'
 for p,sha in ((a,'9cc9d2542cb44b5244c2041ef1073ddf56e5282828bd9c120fb603af89ab81ab'),(b,'ab066239ca3403a5c297fe94c9166e195d9272e4b8677e42bcde3433027dfaaa')):
    assert hashlib.sha256(open(p,'rb').read()).hexdigest()==sha
 c='official-two-missing-S20-PRF-nodes.zip'
 assert hashlib.sha256(open(c,'rb').read()).hexdigest()=='2bfb22e569ae925567709f8a9597eea76be8629e2bb847e3f5dec945f68a5515'
 a,b,c=map(zipfile.ZipFile,(a,b,c))
inventory={};sums=[];edges=[]
with a as z:
 rec=[json.loads(line) for line in z.read('MODEL-CUSTODY.jsonl').splitlines()]
 for r in rec:
    raw=z.read(r['filename']);assert hashlib.sha256(raw).hexdigest()==r['sha256']
    cam,ccd,row,col=map(int,re.search(r'prf-([1-4])-([1-4])-row(\d{4})-col(\d{4})',r['filename']).groups())
    models,errs=read_images(raw)
    m=np.stack([models[y::9,x::9] for y,x in itertools.product(range(9),repeat=2)])
    u=np.stack([errs[y::9,x::9] for y,x in itertools.product(range(9),repeat=2)])
    inventory[cam,ccd,row,col]=(m,u)
    edge=np.ones((13,13),bool);edge[1:-1,1:-1]=False
    total=m.sum(axis=(1,2))
    sums.extend(total.tolist());edges.extend((m[:,edge].sum(axis=1)/total).tolist())
# Add only the two verified missing model nodes.
with c as z:
 rec=[json.loads(line) for line in z.read('MODEL-CUSTODY.jsonl').splitlines()]
 assert len(rec)==2 and len(z.namelist())==3
 for r in rec:
    raw=z.read(r['filename']);assert len(raw)==r['bytes'] and hashlib.sha256(raw).hexdigest()==r['sha256']
    cam,ccd,row,col=map(int,re.search(r'prf-([1-4])-([1-4])-row(\d{4})-col(\d{4})',r['filename']).groups())
    assert (cam,ccd,row,col) in ((2,1,1,1069),(2,1,513,1069)) and (cam,ccd,row,col) not in inventory
    models,errs=read_images(raw)
    assert np.isfinite(models).all() and np.isfinite(errs).all() and np.min(models)>=0 and np.min(errs)>=0
    m=np.stack([models[y::9,x::9] for y,x in itertools.product(range(9),repeat=2)])
    u=np.stack([errs[y::9,x::9] for y,x in itertools.product(range(9),repeat=2)])
    assert np.all(m.sum(axis=(1,2))>0)
    inventory[cam,ccd,row,col]=(m,u)
    edge=np.ones((13,13),bool);edge[1:-1,1:-1]=False
    total=m.sum(axis=(1,2));sums.extend(total.tolist());edges.extend((m[:,edge].sum(axis=1)/total).tolist())
assert len(inventory)==14
print('MODEL_IN_STAMP_SUM_EDGE',json.dumps(dict(sums=stats(sums),edge_fraction=stats(edges))))
rows=(1,513,1025,1536,2048);cols=(45,557,1069,1580,2092)
def bracket(nodes,x):
 if not nodes[0]<=x<=nodes[-1]:return []
 if x in nodes:return [(int(x),1.)]
 for a,b in zip(nodes,nodes[1:]):
    if a<x<b:return [(a,(b-x)/(b-a)),(b,(x-a)/(b-a))]
def centers(v):
 return (math.floor(v),math.floor(v)+1) if v-math.floor(v)==.5 else (math.floor(v+.5),)
def calc(cam,ccd,x,y,mask):
 ww={(cam,ccd,j,i):wr*wc for j,wr in bracket(rows,y) for i,wc in bracket(cols,x)}
 if not ww or not set(ww)<=set(inventory):return None
 m=sum(w*inventory[k][0] for k,w in ww.items());u=sum(w*inventory[k][1] for k,w in ww.items())
 v=[];l=[];h=[];out=False
 for cx,cy in itertools.product(centers(x),centers(y)):
    select=np.array([[(cx+i-6,cy+j-6) in mask for i in range(13)] for j in range(13)])
    out=out or int(select.sum())!=len(mask)
    for a,b in zip(m,u):
        low=np.maximum(a-b,0);up=a+b
        A=a[select].sum();B=a[~select].sum();v.append(A/(A+B))
        al=low[select].sum();ah=up[select].sum();bl=low[~select].sum();bh=up[~select].sum()
        if al+bh<=0 or ah+bl<=0:return None
        l.append(al/(al+bh));h.append(ah/(ah+bl))
 return dict(lo=min(v),hi=max(v),el=min(l),eh=max(h),outside=out)
def capacity(n,t,k):
 if n is None or t is None or t['lo']<=0 or t['el']<=0:return None
 return dict(nominal=k*n['hi']/t['lo'],box=k*n['eh']/t['el'])
def sigma_req(nh,tl,k,out):
 if tl<=0:return None
 return k/(tl+k*(1-nh)) if out else k*nh/tl
def project(ra,dec,v):
 ra,dec,r0,d0=map(math.radians,(ra,dec,v['CRVAL1'],v['CRVAL2']))
 dr=ra-r0
 denom=math.sin(dec)*math.sin(d0)+math.cos(dec)*math.cos(d0)*math.cos(dr)
 assert denom>0
 xi=math.cos(dec)*math.sin(dr)/denom
 eta=(math.sin(dec)*math.cos(d0)-math.cos(dec)*math.sin(d0)*math.cos(dr))/denom
 cd=np.diag([v['CDELT1'],v['CDELT2']])@np.array([[v['PC1_1'],v['PC1_2']],[v['PC2_1'],v['PC2_2']]])
 return np.linalg.solve(cd,np.degrees([xi,eta]))+np.array([v['CRPIX1']-1+v['CRVAL1P'],v['CRPIX2']-1+v['CRVAL2P']])
def tangent_move(ra,dec,alpha_mas,delta_mas):
 a,d=map(math.radians,(ra,dec));q=np.array([math.cos(d)*math.cos(a),math.cos(d)*math.sin(a),math.sin(d)])
 e=np.array([-math.sin(a),math.cos(a),0]);f=np.array([-math.sin(d)*math.cos(a),-math.sin(d)*math.sin(a),math.cos(d)])
 moved=q+math.radians(1/3600000)*(alpha_mas*e+delta_mas*f);moved/=np.linalg.norm(moved)
 return math.degrees(math.atan2(moved[1],moved[0]))%360,math.degrees(math.asin(moved[2]))
def astrom(z,v,dt):
 if not(z['posFlag'] in ('gaia2','tmgaia2') and z['pmFlag']=='gaia2' and z['dr2']):return None
 vals=[z[k] for k in ('RA_orig','Dec_orig','pmRA','pmDEC','e_RA_orig','e_Dec_orig','e_pmRA','e_pmDEC')]
 if any(x is None or not math.isfinite(x) for x in vals) or any(x<0 for x in vals[4:]):return None
 ra,dec=tangent_move(*vals[:2],dt*vals[2],dt*vals[3]);p=project(ra,dec,v)
 # directional Jacobian from symmetric one and two mas finite differences
 jac=[]
 for h in (1,2):
    J=np.column_stack([(project(*tangent_move(ra,dec,h,0),v)-project(*tangent_move(ra,dec,-h,0),v))/(2*h),(project(*tangent_move(ra,dec,0,h),v)-project(*tangent_move(ra,dec,0,-h),v))/(2*h)])
    jac.append(J)
 assert max(abs(jac[0]-jac[1]).ravel())<1e-8
 sig=np.array([vals[4]+abs(dt)*vals[6],vals[5]+abs(dt)*vals[7]])
 sd=np.abs(jac[0])@sig
 return p,float(np.linalg.norm(sd)),sd.tolist()
allrows=[];agg=[]
with b as z:
 for record in inputs:
    sec=record['sec'];g=json.loads(z.read(f'sector{sec:02d}-geometry.json'));a=json.loads(z.read(f'sector{sec:02d}-results.json'));v=g['wcs_declared'];mask=set(map(tuple,g['mask']));cam,ccd=g['camera'],g['ccd']
    old=np.array([(z['rawx'],z['rawy']) for z in g['nominal_xy']]);projected=np.array([project(r['ra'],r['dec'],v) for r in record['arr']]);diff=float(np.max(abs(old-projected)));assert diff<1e-7
    dt=2000+(2457000+statistics.mean(g['time_declared_btjd'])-2451545)/365.25-2015.5
    new=[astrom(r,v,dt) for r in record['arr']]
    nold=[tuple(x) for x in old];shift=[(x+44,y) for x,y in old];mshift={(x+44,y) for x,y in mask}
    coordvariants={'offset44':(shift,mshift),'pm_native':([tuple(x[0]) if x is not None else None for x in new],mask),'pm_offset44':([tuple(x[0]+np.array([44,0])) if x is not None else None for x in new],mshift)}
    variants={}
    for key,(xy,ma) in coordvariants.items():variants[key]=[calc(cam,ccd,*v,ma) if v is not None else None for v in xy]
    out=[]
    for i,r in enumerate(record['arr'][1:],1):
        nb=a['neighbors'][i-1];t=a['target_envelope'];k=r['ratio']/r['depth'];xo,yo=old[i]
        outside=any(sum((cx+dx-6,cy+dy-6) in mask for dx,dy in itertools.product(range(13),repeat=2))!=len(mask) for cx,cy in itertools.product(centers(xo),centers(yo)))
        base={'sector':sec,'ordinal':i,'outside':outside,
            'sigma_nominal':sigma_req(nb['in_stamp_max'],t['in_stamp_min'],k,outside),
            'sigma_box':sigma_req(nb['illustrative_error_box_max'],t['illustrative_error_box_min'],k,outside),
            'movement_pixels':None if new[i] is None else float(np.linalg.norm(new[i][0]-old[i])),
            'formal_sd_radial_pixels':None if new[i] is None else new[i][1],
            'integer_center_changes':None if new[i] is None else centers(new[i][0][0])!=centers(xo) or centers(new[i][0][1])!=centers(yo)}
        for key,vals in variants.items():
            base[key+'_model_available']=vals[i] is not None
            base[key+'_target_available']=vals[0] is not None
            base[key+'_capacity']=capacity(vals[i],vals[0],k)
            n,tv=vals[i],vals[0]
            base[key+'_sigma_nominal']=None if n is None or tv is None else sigma_req(n['hi'],tv['lo'],k,n['outside'])
            base[key+'_sigma_box']=None if n is None or tv is None else sigma_req(n['eh'],tv['el'],k,n['outside'])
        out.append(base)
    def summary(a):
        s=dict(n=len(a),tail_aperture_outside=sum(v['outside'] for v in a),sigma_nominal=stats([v['sigma_nominal'] for v in a]),sigma_box=stats([v['sigma_box'] for v in a]),
            sigma_nominal_ge1=sum(v['sigma_nominal']>=1 for v in a),sigma_box_ge1=sum(v['sigma_box']>=1 for v in a),
            movement=stats([v['movement_pixels'] for v in a]),formal_sd_radial_pix=stats([v['formal_sd_radial_pixels'] for v in a]),integer_center_changes=sum(v['integer_center_changes'] is True for v in a))
        for key in coordvariants:
            s[key]=dict(model_available=sum(v[key+'_model_available'] for v in a),pair_available=sum(v[key+'_capacity'] is not None for v in a),
                        nominal=stats([v[key+'_capacity']['nominal'] if v[key+'_capacity'] else None for v in a]),
                        box=stats([v[key+'_capacity']['box'] if v[key+'_capacity'] else None for v in a]),sigma_nominal=stats([v[key+'_sigma_nominal'] for v in a]),sigma_box=stats([v[key+'_sigma_box'] for v in a]))
        return s
    agg.append(dict(sector=sec,epoch_delta_years=dt,nominal_projection_max_abs_error_pix=diff,target_movement_pixels=None if new[0] is None else float(np.linalg.norm(new[0][0]-old[0])),target_formal_sd_radial_pixels=None if new[0] is None else new[0][1],**summary(out)));allrows+=out
 print('AGGREGATE',json.dumps({'sectors':agg,'overall':summary(allrows)},sort_keys=True))
 print('ROWS',json.dumps(allrows,sort_keys=True))
