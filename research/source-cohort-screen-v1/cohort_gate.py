"""Research-only offline source-conflict qualification, not a null/FAP estimator.
Inputs are supplied metadata records and frozen declarations; no network or astronomy data retrieval.
"""
import hashlib
import json
import math
import os
import pathlib
import re
import sqlite3

MAS_RAD = math.pi / (180 * 3600 * 1000)
AU_KM_YR_S = 4.740470464
SCHEMA = "SINTESYS_SOURCE_COHORT_METADATA_V1"
RELEASES = {"TIC": {"8.2"}, "KIC": {"KIC"}, "EPIC": {"EPIC"}, "GAIA": {"DR2", "DR3", "DR4"}}
COVERAGE_KEYS = {"identity", "astrometry", "aperture", "aperture_membership"}

def require(ok, category="INVALID_METADATA"):
    if not ok:
        raise ValueError(category)

def sha(x):
    return hashlib.sha256(x).hexdigest()

def exact_sha(x):
    require(isinstance(x, str) and re.fullmatch(r"[0-9a-f]{64}", x) is not None, "EVIDENCE_DIGEST_MISSING")
    return x

def unique_json(raw):
    def pairs(xs):
        d = {}
        for k, v in xs:
            require(k not in d, "DUPLICATE_JSON_KEY")
            d[k] = v
        return d
    def bad(_):
        raise ValueError("NONFINITE_JSON")
    return json.loads(raw, object_pairs_hook=pairs, parse_constant=bad)

def canonical(x):
    return json.dumps(x, sort_keys=True, separators=(",", ":"), allow_nan=False).encode("utf-8")

def number(x):
    require(isinstance(x, (int, float)) and not isinstance(x, bool) and math.isfinite(x))
    return float(x)

def integer(x):
    require(isinstance(x, int) and not isinstance(x, bool))
    return x

def identity(x):
    ns, release, ident = x["namespace"], x["release"], x["identifier"]
    require(ns in RELEASES and release in RELEASES[ns], "UNKNOWN_IDENTIFIER_RELEASE")
    # Numeric IDs must arrive as decimal strings; never pass through float.
    require(isinstance(ident, str) and re.fullmatch(r"[1-9][0-9]*", ident) is not None, "IDENTIFIER_NOT_EXACT_DECIMAL")
    require(len(ident) <= 19 and int(ident) <= (2**63 - 1), "IDENTIFIER_OUTSIDE_SIGNED_64_BIT")
    if ns == "TIC":
        require(int(ident) < 2**50, "TIC_ID_RANGE")
    exact_sha(x["evidence_sha256"])
    return ns, release, ident

def alias_decl(ns,release,ident,relation,evidence_sha256):
    value={"namespace":ns,"release":release,"identifier":ident,"relation":relation,
           "evidence_sha256":exact_sha(evidence_sha256)}
    identity(value)
    return value

def tic_v82_aliases(row,evidence_sha256):
    """MAST TIC v8.2 fields, exact strings; positive associations only.
    Nontrivial disposition or dup_id never becomes an adjudicated star.
    """
    exact_sha(evidence_sha256)
    require(isinstance(row["Version"],str) and re.fullmatch(r"[0-9]{8}",row["Version"]) is not None)
    disp=row["disposition"]
    require(disp in (None,"DUPLICATE","ARTIFACT","SPLIT",6,7,8),"UNKNOWN_TIC_DISPOSITION")
    aliases=[alias_decl("TIC","8.2",row["ID"],"IDENTITY",evidence_sha256)]
    for field,ns,rel in (("GAIA","GAIA","DR2"),("KIC","KIC","KIC"),("dup_id","TIC","8.2")):
        ident=row[field]
        if ident not in (None,""):
            aliases.append(alias_decl(ns,rel,ident,"POSSIBLE",evidence_sha256))
    return {"aliases":aliases,"identity_status":"UNRESOLVED_SOURCE_RELATION",
            "nontrivial_tic_disposition":disp is not None or row["dup_id"] not in (None,"")}

def exofop_bridge_aliases(row,table,evidence_sha256):
    """One positive published row; preserve every row externally, never
    use the first/nearest or lookup absence to prove exclusivity."""
    exact_sha(evidence_sha256)
    if table=="TIC_GAIA_DR2_DR3_20260306":
        # Published filtered five-column table; these are possible matches,
        # not a full Gaia neighbourhood or today's source identity census.
        require(number(row["angular_distance"])>=0)
        number(row["magnitude_difference"])
        fields=(("TIC","TIC","8.2"),("dr2_source_id","GAIA","DR2"),("dr3_source_id","GAIA","DR3"))
    elif table=="KEPLER_TIC_20210831":
        fields=(("tid","TIC","8.2"),("kic","KIC","KIC"))
    elif table=="K2_TIC_20210831":
        fields=(("tid","TIC","8.2"),("epic","EPIC","EPIC"))
    else:
        raise ValueError("UNKNOWN_BRIDGE_TABLE")
    return [alias_decl(ns,rel,row[field],"POSSIBLE",evidence_sha256) for field,ns,rel in fields]

def gaia_astrometry_decl(row,release,evidence_sha256,model_margin_mas,model_margin_evidence_sha256,
                         rv_independence_evidence_sha256=None):
    """Gaia published 5D correlations + explicitly supplied RV independence
    approximation. Missing radial velocity or evidence is unresolved, never 0.
    """
    require(release in RELEASES["GAIA"])
    exact_sha(rv_independence_evidence_sha256)
    names=("ra","dec","parallax","pmra","pmdec")
    sigma=[number(row[name+"_error"]) for name in names]
    rv_sigma=number(row["radial_velocity_error"])
    require(all(x>0 for x in sigma+[rv_sigma]))
    c=[[0.0]*6 for _ in range(6)]
    for i in range(5):
        c[i][i]=sigma[i]**2
        for j in range(i+1,5):
            corr=number(row[names[i]+"_"+names[j]+"_corr"])
            require(-1<=corr<=1)
            c[i][j]=c[j][i]=corr*sigma[i]*sigma[j]
    c[5][5]=rv_sigma**2
    covariance6(c)
    return {"source_identity":alias_decl("GAIA",release,row["source_id"],"POSSIBLE",evidence_sha256),
        "evidence_sha256":exact_sha(evidence_sha256),"model_margin_evidence_sha256":exact_sha(model_margin_evidence_sha256),
        "rv_independence_evidence_sha256":rv_independence_evidence_sha256,
        "covariance_origin":"GAIA_5D_PLUS_DECLARED_RV_INDEPENDENCE_APPROXIMATION",
        "model":"UNIFORM_RECTILINEAR_BARYCENTRIC_NO_LIGHT_TIME","frame":"ICRS","epoch_scale":"TCB_JULIAN_YEAR",
        "ra_deg":number(row["ra"]),"dec_deg":number(row["dec"]),"parallax_mas":number(row["parallax"]),
        "pmra_mas_per_yr":number(row["pmra"]),"pmdec_mas_per_yr":number(row["pmdec"]),
        "radial_velocity_km_s":number(row["radial_velocity"]),"ref_epoch_tcb":number(row["ref_epoch"]),
        "covariance6":c,"model_margin_mas":number(model_margin_mas)}

def dot(a,b):
    return math.fsum(x*y for x,y in zip(a,b))

def cross(a,b):
    return (a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0])

def norm(v):
    return math.sqrt(dot(v,v))

def unit(v):
    n=norm(v)
    require(n>0 and math.isfinite(n), "DIRECTION_UNAVAILABLE")
    return tuple(x/n for x in v)

def add(*weighted):
    return tuple(math.fsum(w*v[i] for w,v in weighted) for i in range(3))

def triad(ra,dec):
    a,d=math.radians(ra),math.radians(dec)
    p=(-math.sin(a),math.cos(a),0.0)
    q=(-math.cos(a)*math.sin(d),-math.sin(a)*math.sin(d),math.cos(d))
    r=(math.cos(a)*math.cos(d),math.sin(a)*math.cos(d),math.sin(d))
    return p,q,r

def separation(a,b):
    return math.atan2(norm(cross(a,b)),dot(a,b))

def covariance6(raw):
    require(isinstance(raw,list) and len(raw)==6 and all(isinstance(row,list) and len(row)==6 for row in raw),
            "ASTROMETRY_COVARIANCE_MISSING")
    c=[[number(v) for v in row] for row in raw]
    require(all(c[i][j]==c[j][i] for i in range(6) for j in range(6)), "COVARIANCE_NOT_SYMMETRIC")
    # Strict positive definite Cholesky: incomplete/degenerate/errorful
    # covariance is unavailable, no invented uncertainty or regularization.
    l=[[0.0]*6 for _ in range(6)]
    for i in range(6):
        for j in range(i+1):
            t=c[i][j]-math.fsum(l[i][k]*l[j][k] for k in range(j))
            if i==j:
                require(t>0 and math.isfinite(t), "COVARIANCE_NOT_POSITIVE_DEFINITE")
                l[i][j]=math.sqrt(t)
            else:
                l[i][j]=t/l[j][j]
                require(math.isfinite(l[i][j]), "COVARIANCE_NUMERIC_FAILURE")
    return c

def propagate(ast, protocol):
    """Gaia simplified uniform barycentric rectilinear direction (no light-time).
    Input covariance units [mas(alpha*),mas(dec),mas(parallax),mas/yr,mas/yr,km/s].
    This is conditional on supplied full covariance, radial velocity and margins.
    """
    exact_sha(ast["evidence_sha256"])
    exact_sha(ast["model_margin_evidence_sha256"])
    origin=ast["covariance_origin"]
    require(origin in ("SUPPLIED_FULL_6D_COVARIANCE","GAIA_5D_PLUS_DECLARED_RV_INDEPENDENCE_APPROXIMATION"),
            "COVARIANCE_ORIGIN_UNKNOWN")
    if origin=="GAIA_5D_PLUS_DECLARED_RV_INDEPENDENCE_APPROXIMATION":
        exact_sha(ast["rv_independence_evidence_sha256"])
    require(ast["model"]=="UNIFORM_RECTILINEAR_BARYCENTRIC_NO_LIGHT_TIME"
            and ast["frame"]=="ICRS" and ast["epoch_scale"]=="TCB_JULIAN_YEAR", "ASTROMETRY_FRAME_OR_MODEL_UNKNOWN")
    ra,dec=number(ast["ra_deg"]),number(ast["dec_deg"])
    require(0<=ra<360 and -90<dec<90, "ASTROMETRY_POLE_OR_POSITION_UNAVAILABLE")
    plx=number(ast["parallax_mas"])
    require(plx>0, "DISTANCE_MODEL_UNAVAILABLE")
    ma=number(ast["pmra_mas_per_yr"])*MAS_RAD
    md=number(ast["pmdec_mas_per_yr"])*MAS_RAD
    rv=number(ast["radial_velocity_km_s"])
    dt=number(protocol["comparison_epoch_tcb"])-number(ast["ref_epoch_tcb"])
    mr=plx*MAS_RAD*rv/AU_KM_YR_S
    c=covariance6(ast["covariance6"])
    p,q,r=triad(ra,dec)
    a=1+mr*dt
    w=add((a,r),(dt*ma,p),(dt*md,q))
    wn=norm(w)
    require(wn>0 and math.isfinite(wn), "ASTROMETRY_PROPAGATION_UNAVAILABLE")
    u=unit(w)
    ra1=math.degrees(math.atan2(u[1],u[0]))%360
    dec1=math.degrees(math.atan2(u[2],math.hypot(u[0],u[1])))
    p1,q1,_=triad(ra1,dec1)
    tan=math.tan(math.radians(dec))
    # Derivative columns of unnormalized w, in the declared input units.
    # alpha* tangent parameter; dp/dalpha*=-r+tan(dec)q,
    # dq/dalpha*=-tan(dec)p, dq/ddec=-r.
    dw=[
        add((MAS_RAD*(a-dt*md*tan),p),(-MAS_RAD*dt*ma,r),(MAS_RAD*dt*ma*tan,q)),
        add((MAS_RAD*a,q),(-MAS_RAD*dt*md,r)),
        add((dt*MAS_RAD*rv/AU_KM_YR_S,r)),
        add((dt*MAS_RAD,p)),add((dt*MAS_RAD,q)),
        add((dt*MAS_RAD*plx/AU_KM_YR_S,r))]
    j=[[dot(t,v)/wn/MAS_RAD for v in dw] for t in (p1,q1)]
    out=[[math.fsum(j[i][k]*c[k][l]*j[h][l] for k in range(6) for l in range(6))
          for h in range(2)] for i in range(2)]
    ca,cb,cd=out[0][0],(out[0][1]+out[1][0])/2,out[1][1]
    require(all(math.isfinite(x) for x in (ca,cb,cd)) and ca>0 and cd>0
            and ca*cd>=cb*cb, "PROPAGATED_COVARIANCE_UNAVAILABLE")
    maxvar=(ca+cd+math.hypot(ca-cd,2*cb))/2
    k=number(protocol["sigma_multiplier"])
    margin=number(ast["model_margin_mas"])
    system=number(protocol["systematic_margin_mas"])
    require(k>0 and margin>=0 and system>=0)
    radius=(k*math.sqrt(maxvar)+margin+system)*MAS_RAD
    require(0<=radius<math.pi/2, "ASTROMETRY_ENVELOPE_UNBOUNDED")
    return u,radius,out,j

def tess_aperture_pixels(mask_words, origin_row, origin_col, product_sha256, aperture_hdu_sha256, detector_origin_evidence_sha256):
    """Decode supplied TESS APERTURE words (ICD Table 15): bit 0 collected,
    bit 1 optimal photometry. LC and TPF share this mask. FITS byte/HDU
    authentication and detector origin must be established upstream."""
    for x in (product_sha256,aperture_hdu_sha256,detector_origin_evidence_sha256):exact_sha(x)
    r0,c0=integer(origin_row),integer(origin_col)
    require(r0>=0 and c0>=0 and isinstance(mask_words,list) and mask_words,"MASK_ORIGIN_UNAVAILABLE")
    require(isinstance(mask_words[0],list) and mask_words[0],"MASK_SHAPE_INVALID")
    width=len(mask_words[0]);pixels=[]
    for r,row in enumerate(mask_words):
        require(isinstance(row,list) and len(row)==width,"MASK_SHAPE_INVALID")
        for c,raw in enumerate(row):
            raw=integer(raw)
            require(0<=raw<=2**31-1,"MASK_WORD_INVALID")
            if raw&2:
                require(raw&1,"OPTIMAL_PIXEL_NOT_COLLECTED")
                pixels.append([r0+r,c0+c])
    require(pixels,"NO_OPTIMAL_PIXELS")
    return pixels

def aperture_cap(ap):
    """Conservative cap enclosing declared geodesic vertex envelope and margin.
    The supplied WCS/PRF evidence is required; this code does not derive it.
    """
    for k in ("product_sha256","mask_sha256","wcs_sha256","prf_sha256","footprint_evidence_sha256"):
        exact_sha(ap[k])
    require(ap["frame"]=="ICRS" and ap["boundary"]=="DECLARED_CONSERVATIVE_GEODESIC_ENVELOPE_OF_ACTUAL_APERTURE_AND_PRF_SUPPORT",
            "APERTURE_FOOTPRINT_UNAVAILABLE")
    number(ap["epoch_tcb"])
    verts=[]
    for p in ap["vertices_ra_dec_deg"]:
        require(isinstance(p,list) and len(p)==2)
        ra,dec=map(number,p)
        require(0<=ra<360 and -90<=dec<=90)
        verts.append(triad(ra,dec)[2])
    require(len(verts)>=3 and len(set(verts))>=3, "APERTURE_POLYGON_UNAVAILABLE")
    center=unit(tuple(math.fsum(v[i] for v in verts) for i in range(3)))
    margin=number(ap["boundary_prf_margin_arcsec"])*1000*MAS_RAD
    require(margin>=0)
    radius=max(separation(center,v) for v in verts)+margin
    # A cap smaller than a hemisphere is geodesically convex. A broader
    # declared support is not silently narrowed for indexing.
    require(0<=radius<math.pi/2,"APERTURE_ENVELOPE_UNBOUNDED")
    return center,radius

def bbox(u,r):
    chord=2*math.sin(r/2)
    return tuple(z for v in u for z in (math.nextafter(v-chord,-math.inf),math.nextafter(v+chord,math.inf)))

DDL = """
PRAGMA foreign_keys=ON;
CREATE TABLE IF NOT EXISTS meta(k TEXT PRIMARY KEY,v TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS target(id INTEGER PRIMARY KEY, token TEXT UNIQUE NOT NULL, partition_name TEXT NOT NULL,
 row_sha TEXT NOT NULL, unresolved TEXT NOT NULL, component INTEGER,status TEXT);
CREATE TABLE IF NOT EXISTS component_summary(id INTEGER PRIMARY KEY,n INTEGER NOT NULL,p INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS parent(id INTEGER PRIMARY KEY,parent INTEGER NOT NULL,rank INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS alias(target INTEGER,ns TEXT,release TEXT,ident TEXT,kind TEXT,evidence TEXT,
 PRIMARY KEY(target,ns,release,ident,kind,evidence));
CREATE INDEX IF NOT EXISTS alias_lookup ON alias(ns,release,ident,kind,target);
CREATE TABLE IF NOT EXISTS pixel(target INTEGER,mission TEXT,block TEXT,detector TEXT,row_no INTEGER,col_no INTEGER,
 PRIMARY KEY(target,mission,block,detector,row_no,col_no));
CREATE INDEX IF NOT EXISTS pixel_lookup ON pixel(mission,block,detector,row_no,col_no,target);
CREATE TABLE IF NOT EXISTS cap(id INTEGER PRIMARY KEY,target INTEGER,kind TEXT,x REAL,y REAL,z REAL,r REAL,evidence TEXT);
CREATE VIRTUAL TABLE IF NOT EXISTS cap_box USING rtree(id,minx,maxx,miny,maxy,minz,maxz);
CREATE TABLE IF NOT EXISTS edge(a INTEGER,b INTEGER,kind TEXT,PRIMARY KEY(a,b,kind));
"""

class Graph:
    def __init__(self, path):
        p=pathlib.Path(path)
        require(not p.is_symlink() and (not p.exists() or p.is_file()),"INDEX_PATH_NOT_REGULAR")
        self.db=sqlite3.connect(path)
        try:
            tables={r[0] for r in self.db.execute("SELECT name FROM sqlite_master WHERE type='table'")}
            if tables:
                require("meta" in tables and self.meta("schema")==SCHEMA,"UNOWNED_OR_UNKNOWN_INDEX_SCHEMA")
            self.db.execute("PRAGMA journal_mode=WAL")
            self.db.execute("PRAGMA synchronous=FULL")
            self.db.executescript(DDL)
            with self.db:self.put("schema",SCHEMA)
        except BaseException:
            self.db.close()
            raise
    def close(self):
        self.db.close()
    def meta(self,k):
        r=self.db.execute("SELECT v FROM meta WHERE k=?",(k,)).fetchone()
        return r[0] if r else None
    def put(self,k,v):
        self.db.execute("INSERT INTO meta VALUES(?,?) ON CONFLICT(k) DO UPDATE SET v=excluded.v",(k,str(v)))
    def root(self,t):
        path=[];seen=set()
        while True:
            require(t not in seen,"GRAPH_PARENT_CYCLE")
            seen.add(t)
            p=self.db.execute("SELECT parent FROM parent WHERE id=?",(t,)).fetchone()
            require(p is not None,"GRAPH_PARENT_MISSING")
            if p[0]==t:break
            path.append(t);t=p[0]
        self.db.executemany("UPDATE parent SET parent=? WHERE id=?",((t,i) for i in path))
        return t
    def link(self,a,b,kind):
        if a==b:return
        a,b=sorted((a,b))
        self.db.execute("INSERT OR IGNORE INTO edge VALUES(?,?,?)",(a,b,kind))
        x,y=self.root(a),self.root(b)
        if x==y:return
        rx=self.db.execute("SELECT rank FROM parent WHERE id=?",(x,)).fetchone()[0]
        ry=self.db.execute("SELECT rank FROM parent WHERE id=?",(y,)).fetchone()[0]
        if (rx,-x)<(ry,-y):x,y,rx,ry=y,x,ry,rx
        self.db.execute("UPDATE parent SET parent=? WHERE id=?",(x,y))
        if rx==ry:self.db.execute("UPDATE parent SET rank=rank+1 WHERE id=?",(x,))
    def put_alias(self,t,entry,kind):
        ns,rel,i=identity(entry)
        # Star links suffice for conflict closure, with separate confirmed
        # and member anchors; no O(n^2) clique or neighbour cap.
        for other_kind,reason in (
            ("IDENTITY","SHARED_RELEASE_QUALIFIED_IDENTIFIER" if kind=="IDENTITY" else
                "SHARED_APERTURE_SOURCE_KEY" if kind=="MEMBER" else "POSSIBLE_CATALOGUE_ALIAS"),
            ("POSSIBLE","SHARED_APERTURE_SOURCE_KEY" if kind=="MEMBER" else "POSSIBLE_CATALOGUE_ALIAS"),
            ("MEMBER","SHARED_APERTURE_SOURCE_KEY")):
            p=self.db.execute("SELECT min(target) FROM alias WHERE ns=? AND release=? AND ident=? AND kind=? AND target<>?",
                (ns,rel,i,other_kind,t)).fetchone()[0]
            if p is not None:self.link(t,p,reason)
        self.db.execute("INSERT OR IGNORE INTO alias VALUES(?,?,?,?,?,?)",(t,ns,rel,i,kind,entry["evidence_sha256"]))
    def put_pixel(self,t,ap,pixel):
        require(isinstance(pixel,list) and len(pixel)==2)
        row,col=map(integer,pixel)
        require(row>=0 and col>=0)
        key=(ap["mission"],ap["block"],ap["detector"],row,col)
        require(all(isinstance(x,str) and x for x in key[:3]),"APERTURE_DETECTOR_SCOPE_UNKNOWN")
        other=self.db.execute("SELECT min(target) FROM pixel WHERE mission=? AND block=? AND detector=? AND row_no=? AND col_no=? AND target<>?",
            (*key,t)).fetchone()[0]
        if other is not None:self.link(t,other,"SHARED_PIXEL_IN_DECLARED_OBSERVATION_BLOCK")
        self.db.execute("INSERT OR IGNORE INTO pixel VALUES(?,?,?,?,?,?)",(t,*key))
    def put_cap(self,t,kind,u,r,evidence):
        xa,xb,ya,yb,za,zb=bbox(u,r)
        # SQLite RTree outward-rounds stored bounds. Query all overlapping
        # boxes; exact angular cap check then removes broad-phase extras.
        cursor=self.db.execute("""SELECT c.target,c.kind,c.x,c.y,c.z,c.r FROM cap_box b JOIN cap c ON b.id=c.id
            WHERE c.target<>? AND b.minx<=? AND b.maxx>=?
             AND b.miny<=? AND b.maxy>=? AND b.minz<=? AND b.maxz>=?""",
            (t,xb,xa,yb,ya,zb,za))
        for other,other_kind,x,y,z,rr in cursor:
            if separation(u,(x,y,z))<=r+rr+8*math.ulp(1.0):
                if kind!=other_kind:
                    reason="POSSIBLE_DECLARED_SOURCE_APERTURE_ENVELOPE_OVERLAP"
                elif kind=="SOURCE":
                    reason="POSSIBLE_ASTROMETRIC_ENVELOPE_OVERLAP"
                else:
                    reason="POSSIBLE_DECLARED_APERTURE_ENVELOPE_OVERLAP"
                self.link(t,other,reason)
        cid=self.db.execute("INSERT INTO cap(target,kind,x,y,z,r,evidence) VALUES(?,?,?,?,?,?,?)",(t,kind,*u,r,evidence)).lastrowid
        self.db.execute("INSERT INTO cap_box VALUES(?,?,?,?,?,?,?)",(cid,xa,xb,ya,yb,za,zb))
    def ingest(self,t,row,digest,protocol):
        token,part=row["token"],row["partition"]
        require(isinstance(token,str) and token and part in protocol["partition_counts"],"UNKNOWN_TARGET_OR_PARTITION")
        coverage=row.get("coverage",{})
        unresolved=set(k.upper()+"_COVERAGE_UNAVAILABLE" for k in COVERAGE_KEYS if coverage.get(k)!="DECLARED_COMPLETE")
        if row.get("identity_status")!="ADJUDICATED_DECLARATION":unresolved.add("IDENTITY_UNRESOLVED")
        self.db.execute("INSERT INTO target VALUES(?,?,?,?,?,NULL,NULL)",(t,token,part,digest,""))
        self.db.execute("INSERT INTO parent VALUES(?,?,0)",(t,t))
        aliases=row.get("aliases",[])
        confirmed=[]
        for entry in aliases:
            relation=entry.get("relation")
            require(relation in ("IDENTITY","POSSIBLE"),"ALIAS_RELATION_UNKNOWN")
            key=identity(entry)
            self.put_alias(t,entry,relation)
            if relation=="IDENTITY":confirmed.append(key)
            else:unresolved.add("POSSIBLE_ALIAS_UNADJUDICATED")
        if not confirmed:unresolved.add("SOURCE_IDENTIFIER_UNAVAILABLE")
        # A single claimed source cannot have conflicting confirmed IDs
        # within the same namespace/release. Preserve every known edge.
        confirmed_by_release={}
        for ns,rel,ident in confirmed:
            confirmed_by_release.setdefault((ns,rel),set()).add(ident)
        if any(len(ids)>1 for ids in confirmed_by_release.values()):
            unresolved.add("CONTRADICTORY_CONFIRMED_SOURCE_IDENTIFIERS")
        ast=row.get("astrometry")
        ast_key=None
        if ast is None:unresolved.add("ASTROMETRY_UNAVAILABLE")
        else:
            try:
                require(identity(ast["source_identity"]) in confirmed and ast["source_identity"]["namespace"]=="GAIA",
                        "ASTROMETRIC_SOURCE_UNADJUDICATED")
                ast_key=identity(ast["source_identity"])
                u,r,_,_=propagate(ast,protocol)
                self.put_cap(t,"SOURCE",u,r,ast["evidence_sha256"])
            except (ValueError,KeyError,TypeError,OverflowError,ZeroDivisionError):
                unresolved.add("ASTROMETRY_PROPAGATION_UNAVAILABLE")
        aps=row.get("apertures",[])
        if not aps:unresolved.add("APERTURE_UNAVAILABLE")
        for ap in aps:
            try:
                exact_sha(ap["product_sha256"]);exact_sha(ap["mask_sha256"])
                require(ap["mission"] in ("TESS","KEPLER","K2") and isinstance(ap["block"],str) and ap["block"]
                        and isinstance(ap["detector"],str) and ap["detector"],"APERTURE_DETECTOR_SCOPE_UNKNOWN")
                pixels=ap["pixels"]
                require(isinstance(pixels,list) and pixels,"APERTURE_PIXELS_UNAVAILABLE")
                for pixel in pixels:self.put_pixel(t,ap,pixel)
                u,r=aperture_cap(ap)
                self.put_cap(t,"APERTURE",u,r,ap["footprint_evidence_sha256"])
            except (ValueError,KeyError,TypeError,OverflowError,ZeroDivisionError):
                unresolved.add("APERTURE_ENVELOPE_UNAVAILABLE")
            members=ap.get("members",[])
            if ap.get("membership_coverage")!="DECLARED_COMPLETE" or not members:
                unresolved.add("APERTURE_MEMBERSHIP_UNAVAILABLE")
            member_keys=set()
            for entry in members:
                member_keys.add(identity(entry))
                self.put_alias(t,entry,"MEMBER")
            if ast_key is None or ast_key not in member_keys:
                unresolved.add("APERTURE_TARGET_SOURCE_MEMBERSHIP_UNRESOLVED")
        self.db.execute("UPDATE target SET unresolved=? WHERE id=?",(json.dumps(sorted(unresolved)),t))
    def finalize(self,protocol):
        actual=dict(self.db.execute("SELECT partition_name,count(*) FROM target GROUP BY partition_name"))
        expected={k:v for k,v in protocol["partition_counts"].items() if v}
        require(actual==expected,"FROZEN_PARTITION_COUNT_MISMATCH")
        for (t,) in self.db.execute("SELECT id FROM target ORDER BY id"):
            self.db.execute("UPDATE target SET component=? WHERE id=?",(self.root(t),t))
        global_unresolved=self.db.execute("SELECT count(*) FROM target WHERE unresolved<>'[]'").fetchone()[0]
        # A missing counterpart mapping prevents a no-conflict status for
        # all remaining isolated targets. A graph component is not a
        # statistical independence block.
        self.db.execute("""INSERT INTO component_summary(id,n,p)
            SELECT component,count(*),count(DISTINCT partition_name) FROM target GROUP BY component""")
        self.db.execute("""UPDATE target SET status=(SELECT CASE WHEN c.p>1 THEN 'CROSS_PARTITION_CONFLICT'
            WHEN c.n>1 THEN 'WITHIN_PARTITION_CONSERVATIVE_CONFLICT'
            WHEN target.unresolved<>'[]' THEN 'SOURCE_METADATA_UNRESOLVED'
            WHEN ? > 0 THEN 'COMPARISON_COVERAGE_UNRESOLVED'
            ELSE 'NO_CONFLICT_IN_DECLARED_METADATA_ONLY' END FROM component_summary c WHERE c.id=target.component)""",
            (global_unresolved,))
        require(self.db.execute("SELECT count(*) FROM target WHERE status IS NULL").fetchone()[0]==0)
        self.put("graph_sha",self.graph_digest())
        self.put("complete",1)
    def graph_digest(self):
        h=hashlib.sha256()
        for table,order in (("target","id"),("parent","id"),("component_summary","id"),("alias","target,ns,release,ident,kind,evidence"),
                            ("pixel","target,mission,block,detector,row_no,col_no"),("cap","id"),("cap_box","id"),
                            ("edge","a,b,kind")):
            h.update(table.encode()+b"\x00")
            for row in self.db.execute(f"SELECT * FROM {table} ORDER BY {order}"):
                raw=canonical(list(row))
                h.update(len(raw).to_bytes(8,"big"));h.update(raw)
        return h.hexdigest()
    def summary(self):
        require(self.meta("complete")=="1","PARTIAL_INDEX_NOT_QUALIFIED")
        require(self.db.execute("PRAGMA quick_check").fetchone()==("ok",),"INDEX_INTEGRITY_FAILURE")
        require(self.db.execute("SELECT rtreecheck('cap_box')").fetchone()==("ok",),"SPATIAL_INDEX_INTEGRITY_FAILURE")
        require(self.meta("graph_sha")==self.graph_digest(),"DERIVED_GRAPH_DIGEST_MISMATCH")
        global_unresolved=self.db.execute("SELECT count(*) FROM target WHERE unresolved<>'[]'").fetchone()[0]
        rows=self.db.execute("SELECT status,count(*) FROM target GROUP BY status")
        return {"schema":SCHEMA,"status":"METADATA_SCREEN_ONLY",
            "target_count":self.db.execute("SELECT count(*) FROM target").fetchone()[0],
            "declared_metadata_unresolved_count":global_unresolved,"counts":dict(rows),
            "graph_sha256":self.meta("graph_sha"),
            "edge_counts":dict(self.db.execute("SELECT kind,count(*) FROM edge GROUP BY kind")),
            "statistical_independence_proven":False,"certified_null_controls":None,
            "calibration_eligible_count":None,"fap":None,"fpp":None,"nfpp":None,
            "provider_completeness_independently_verified":False}

def hash_stream(stream):
    stream.seek(0)
    h=hashlib.sha256()
    for block in iter(lambda:stream.read(1024*1024),b""):h.update(block)
    stream.seek(0)
    return h.hexdigest()

def run_index(db_path,ndjson_path,protocol,commit_rows=1000,stop_after=None):
    """Persistent resumable SQLite index over exact caller-pinned NDJSON.
    stop_after is solely a test/infrastructure yield hook, never a target filter.
    Incomplete index never returns a metadata qualification summary.
    """
    require(protocol["schema"]==SCHEMA)
    exact_sha(protocol["input_sha256"]);exact_sha(protocol["protocol_evidence_sha256"])
    require(number(protocol["sigma_multiplier"])>0 and number(protocol["systematic_margin_mas"])>=0)
    number(protocol["comparison_epoch_tcb"])
    require(isinstance(protocol["partition_counts"],dict) and protocol["partition_counts"]
            and all(isinstance(k,str) and k and integer(v)>=0 for k,v in protocol["partition_counts"].items()))
    require(integer(commit_rows)>0)
    expected=protocol["input_sha256"]
    psha=sha(canonical(protocol))
    path=pathlib.Path(ndjson_path)
    require(path.is_file() and not path.is_symlink(),"INPUT_NOT_REGULAR")
    fd=os.open(path,os.O_RDONLY|os.O_NOFOLLOW)
    with os.fdopen(fd,"rb") as stream:
        require(hash_stream(stream)==expected,"INPUT_SHA_MISMATCH")
        graph=Graph(db_path)
        try:
            db=graph.db
            with db:
                if graph.meta("input_sha") is None:
                    graph.put("input_sha",expected);graph.put("protocol_sha",psha)
                    graph.put("next_ordinal",1);graph.put("complete",0)
                require(graph.meta("input_sha")==expected and graph.meta("protocol_sha")==psha,"RESUME_SCOPE_MISMATCH")
            next_ord=int(graph.meta("next_ordinal"))
            require(next_ord>=1)
            require(db.execute("SELECT count(*) FROM target").fetchone()[0]==next_ord-1,"RESUME_PREFIX_COUNT_MISMATCH")
            require(db.execute("SELECT count(*) FROM parent").fetchone()[0]==next_ord-1,"RESUME_PARENT_COUNT_MISMATCH")
            raw_hash=hashlib.sha256()
            count=0
            for ordinal,line in enumerate(stream,1):
                count=ordinal;raw_hash.update(line);digest=sha(line)
                if ordinal<next_ord:
                    saved=db.execute("SELECT row_sha FROM target WHERE id=?",(ordinal,)).fetchone()
                    require(saved is not None and saved[0]==digest,"RESUME_ROW_BYTES_MISMATCH")
                    continue
                require(graph.meta("complete")!="1","COMPLETE_INDEX_HAS_MISSING_SUFFIX")
                row=unique_json(line)
                graph.ingest(ordinal,row,digest,protocol)
                graph.put("next_ordinal",ordinal+1)
                if ordinal%commit_rows==0:
                    db.commit()
                if stop_after is not None and ordinal>=stop_after:
                    db.commit()
                    return {"status":"PARTIAL_INDEX_NOT_QUALIFIED"}
            require(count==sum(protocol["partition_counts"].values()) and raw_hash.hexdigest()==expected
                    and hash_stream(stream)==expected,"INPUT_CHANGED_OR_ROSTER_COUNT_MISMATCH")
            if graph.meta("complete")!="1":
                graph.finalize(protocol)
                db.commit()
            return graph.summary()
        except BaseException:
            graph.db.rollback()
            raise
        finally:
            graph.close()

if __name__=="__main__":
    import argparse
    parser=argparse.ArgumentParser(description="Offline declared source-metadata conflict screen (not independence).")
    parser.add_argument("protocol")
    parser.add_argument("metadata")
    parser.add_argument("index")
    args=parser.parse_args()
    try:
        # CLI local trusted input only; no target rows or exceptions emitted.
        with open(args.protocol,"rb") as f: protocol=unique_json(f.read())
        result=run_index(args.index,args.metadata,protocol)
        print(json.dumps(result,sort_keys=True,allow_nan=False))
    except Exception:
        print("SOURCE_METADATA_SCREEN_UNAVAILABLE")
        raise SystemExit(1)
