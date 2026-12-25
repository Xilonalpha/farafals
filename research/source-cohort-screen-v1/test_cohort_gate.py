import copy
import math
import pathlib
import sqlite3
import tempfile
import unittest

import cohort_gate as g

H="a"*64
G="b"*64

def alias(i,ns="GAIA",release="DR3",relation="IDENTITY"):
    return g.alias_decl(ns,release,str(i),relation,H)

def astro(i,ra=25.,dec=15.):
    return {"source_identity":alias(i),"evidence_sha256":H,"model_margin_evidence_sha256":H,
        "covariance_origin":"SUPPLIED_FULL_6D_COVARIANCE","model":"UNIFORM_RECTILINEAR_BARYCENTRIC_NO_LIGHT_TIME",
        "frame":"ICRS","epoch_scale":"TCB_JULIAN_YEAR","ref_epoch_tcb":2016.,
        "ra_deg":ra,"dec_deg":dec,"parallax_mas":50.,"pmra_mas_per_yr":120.,"pmdec_mas_per_yr":-90.,
        "radial_velocity_km_s":40.,"covariance6":[[float(i==j) for j in range(6)] for i in range(6)],
        "model_margin_mas":0.1}

def model(i,partition="reference",ra=25.,dec=15.,pixel=1):
    return {"token":"synthetic-"+str(i),"partition":partition,"identity_status":"ADJUDICATED_DECLARATION",
        "coverage":{k:"DECLARED_COMPLETE" for k in g.COVERAGE_KEYS},
        "aliases":[alias(i)],"astrometry":astro(i,ra,dec),
        "apertures":[{"mission":"TESS","block":"synthetic-sector","detector":"synthetic-detector",
            "product_sha256":H,"mask_sha256":H,"wcs_sha256":H,"prf_sha256":H,"footprint_evidence_sha256":H,
            "frame":"ICRS","boundary":"DECLARED_CONSERVATIVE_GEODESIC_ENVELOPE_OF_ACTUAL_APERTURE_AND_PRF_SUPPORT",
            "epoch_tcb":2020.,"vertices_ra_dec_deg":[[ra,dec],[ra+0.001,dec],[ra,dec+0.001]],
            "boundary_prf_margin_arcsec":0.1,"pixels":[[pixel,1]],"membership_coverage":"DECLARED_COMPLETE",
            "members":[alias(i)]}]}

def protocol(raw,rows):
    return {"schema":g.SCHEMA,"input_sha256":g.sha(raw),"protocol_evidence_sha256":G,
            "sigma_multiplier":3.,"systematic_margin_mas":0.,"comparison_epoch_tcb":2020.,
            "partition_counts":{k:sum(r["partition"]==k for r in rows) for k in {r["partition"] for r in rows}}}

class GateTest(unittest.TestCase):
    def execute(self,rows,fn):
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d)/"input.ndjson";db=pathlib.Path(d)/"index.sqlite"
            raw=b"".join(g.canonical(row)+b"\n" for row in rows);p.write_bytes(raw)
            return fn(db,p,protocol(raw,rows))

    def test_exact_identifiers_and_release_namespaces(self):
        big="9223372036854775807"
        self.assertEqual(g.identity(alias(big))[2],big)
        self.assertNotEqual(g.identity(alias(big)),g.identity(alias(big,release="DR2")))
        self.assertNotEqual(g.identity(alias(12,"KIC","KIC")),g.identity(alias(12,"EPIC","EPIC")))
        for invalid in ("9223372036854775808","01",1.0,True):
            x=alias(5);x["identifier"]=invalid
            with self.assertRaises(ValueError):g.identity(x)

    def test_catalogue_bridges_remain_possible(self):
        r={"Version":"20200801","ID":"8","GAIA":"1234567890123456789","KIC":"24","dup_id":"9","disposition":"SPLIT"}
        a=g.tic_v82_aliases(r,H)
        self.assertEqual(a["identity_status"],"UNRESOLVED_SOURCE_RELATION")
        self.assertTrue(a["nontrivial_tic_disposition"])
        self.assertEqual(sum(x["relation"]=="POSSIBLE" for x in a["aliases"]),3)
        row={"TIC":"8","dr2_source_id":"1234567890123456789","dr3_source_id":"2234567890123456789",
             "angular_distance":0.01,"magnitude_difference":0.1}
        b=g.exofop_bridge_aliases(row,"TIC_GAIA_DR2_DR3_20260306",H)
        self.assertTrue(all(x["relation"]=="POSSIBLE" for x in b))
        row["dr3_source_id"]="3234567890123456789"
        self.assertNotEqual(g.identity(b[-1]),g.identity(g.exofop_bridge_aliases(row,"TIC_GAIA_DR2_DR3_20260306",H)[-1]))

    def test_covariance_adapter_missing_rv_and_spd(self):
        row={"source_id":"1234567890123456789","ra":25.,"dec":15.,"parallax":50.,"pmra":120.,"pmdec":-90.,
             "radial_velocity":40.,"radial_velocity_error":1.,"ref_epoch":2016.}
        names=("ra","dec","parallax","pmra","pmdec")
        for i,k in enumerate(names):
            row[k+"_error"]=1.
            for j in range(i+1,5):row[k+"_"+names[j]+"_corr"]=0.1
        with self.assertRaises(ValueError):g.gaia_astrometry_decl(row,"DR3",H,0.1,H)
        a=g.gaia_astrometry_decl(row,"DR3",H,0.1,H,G)
        self.assertEqual(a["covariance6"][0][1],0.1)
        p=protocol(b"",[]);_,_,cov,_=g.propagate(a,p)
        self.assertGreater(cov[0][0],0.)
        bad=copy.deepcopy(a);bad["covariance6"][0][0]=-1.
        with self.assertRaises(ValueError):g.propagate(bad,p)
        row["radial_velocity"]=None
        with self.assertRaises(ValueError):g.gaia_astrometry_decl(row,"DR3",H,0.1,H,G)

    def test_tangent_jacobian_independent_finite_differences(self):
        a=astro(1,317.,-45.);p=protocol(b"",[]);p["comparison_epoch_tcb"]=2070.
        u,r,c,j=g.propagate(a,p)
        # Separate Cartesian position+velocity construction at parsec scale.
        def oracle(x):
            alpha,delta=map(math.radians,(x["ra_deg"],x["dec_deg"]))
            ca,sa,cd,sd=math.cos(alpha),math.sin(alpha),math.cos(delta),math.sin(delta)
            xyz=(ca*cd,sa*cd,sd);east=(-sa,ca,0.);north=(-ca*sd,-sa*sd,cd)
            distance=1000./x["parallax_mas"];dt=p["comparison_epoch_tcb"]-x["ref_epoch_tcb"]
            v=[distance*(x["pmra_mas_per_yr"]*east[k]+x["pmdec_mas_per_yr"]*north[k])*g.MAS_RAD+
               x["radial_velocity_km_s"]*xyz[k]*1000*g.MAS_RAD/g.AU_KM_YR_S for k in range(3)]
            y=[distance*xyz[k]+dt*v[k] for k in range(3)]
            n=math.sqrt(sum(z*z for z in y));return [z/n for z in y]
        ra=math.atan2(u[1],u[0]);dec=math.atan2(u[2],math.hypot(u[0],u[1]))
        axes=((-math.sin(ra),math.cos(ra),0.),(-math.cos(ra)*math.sin(dec),-math.sin(ra)*math.sin(dec),math.cos(dec)))
        fields=("ra_deg","dec_deg","parallax_mas","pmra_mas_per_yr","pmdec_mas_per_yr","radial_velocity_km_s")
        for k,field in enumerate(fields):
            h=10.;scale=1.
            if k<2:scale=1./3600000/(math.cos(math.radians(a["dec_deg"])) if k==0 else 1.)
            if k==2:h=0.1
            if k==5:h=0.1
            b,d=copy.deepcopy(a),copy.deepcopy(a);b[field]+=h*scale;d[field]-=h*scale
            up,um=oracle(b),oracle(d)
            for i,axis in enumerate(axes):
                fd=sum(t*(x-y) for t,x,y in zip(axis,up,um))/(2*h*g.MAS_RAD)
                self.assertAlmostEqual(fd,j[i][k],delta=0.0002)
        p["comparison_epoch_tcb"]=2016.
        _,_,c,_=g.propagate(a,p)
        self.assertAlmostEqual(c[0][0],1.,places=10);self.assertAlmostEqual(c[1][1],1.,places=10)

    def test_mask_optimal_pixels_only(self):
        self.assertEqual(g.tess_aperture_pixels([[0,1,3],[7,4,0]],10,20,H,H,G),[[10,22],[11,20]])
        with self.assertRaises(ValueError):g.tess_aperture_pixels([[2]],0,0,H,H,G)
        with self.assertRaises(ValueError):g.tess_aperture_pixels([[3],[3,4]],0,0,H,H,G)

    def test_rtree_wrap_pole_boundary_no_neighbor_cut(self):
        with tempfile.TemporaryDirectory() as d:
            graph=g.Graph(pathlib.Path(d)/"g.sqlite")
            try:
                for i in range(1,5):
                    graph.db.execute("INSERT INTO parent VALUES(?,?,0)",(i,i))
                graph.db.execute("INSERT INTO parent VALUES(5,5,0)")
                # Near RA seam and near pole: boundary intersection.
                r=math.radians(0.001)
                for i,ra,dec in ((1,359.999,0),(2,0.001,0),(3,0,89.9995),(4,180,89.9995)):
                    graph.put_cap(i,"SOURCE",g.triad(ra,dec)[2],r,H)
                self.assertEqual(graph.root(1),graph.root(2))
                self.assertEqual(graph.root(3),graph.root(4))
                self.assertNotEqual(graph.root(1),graph.root(3))
                graph.put_cap(5,"APERTURE",g.triad(0.001,0)[2],r,H)
                self.assertEqual(graph.root(1),graph.root(5))
                self.assertEqual(graph.db.execute("SELECT count(*) FROM edge WHERE kind='POSSIBLE_DECLARED_SOURCE_APERTURE_ENVELOPE_OVERLAP'").fetchone()[0],2)
                self.assertEqual(graph.db.execute("SELECT rtreecheck('cap_box')").fetchone()[0],"ok")
            finally:graph.close()

    def test_disjoint_declarations_not_independence(self):
        rows=[model(1,ra=25.,pixel=1),model(2,"validation",ra=50.,pixel=2)]
        out=self.execute(rows,lambda db,p,pr:g.run_index(db,p,pr))
        self.assertEqual(out["counts"],{"NO_CONFLICT_IN_DECLARED_METADATA_ONLY":2})
        self.assertFalse(out["statistical_independence_proven"])
        self.assertFalse(out["provider_completeness_independently_verified"])
        for k in ("certified_null_controls","calibration_eligible_count","fap","fpp","nfpp"):self.assertIsNone(out[k])

    def test_unknown_counterpart_blocks_clean_result(self):
        rows=[model(1,ra=25.,pixel=1),model(2,"validation",ra=50.,pixel=2)]
        rows[1]["astrometry"]=None
        out=self.execute(rows,lambda db,p,pr:g.run_index(db,p,pr))
        self.assertEqual(out["counts"],{"COMPARISON_COVERAGE_UNRESOLVED":1,"SOURCE_METADATA_UNRESOLVED":1})
        rows[1]=model(2,"validation",ra=50.,pixel=2)
        rows[1]["aliases"].append(alias(99))
        out=self.execute(rows,lambda db,p,pr:g.run_index(db,p,pr))
        self.assertEqual(out["counts"],{"COMPARISON_COVERAGE_UNRESOLVED":1,"SOURCE_METADATA_UNRESOLVED":1})
        rows[1]=model(2,"validation",ra=50.,pixel=2)
        rows[1]["apertures"][0]["members"]=[alias(99)]
        out=self.execute(rows,lambda db,p,pr:g.run_index(db,p,pr))
        self.assertEqual(out["counts"],{"COMPARISON_COVERAGE_UNRESOLVED":1,"SOURCE_METADATA_UNRESOLVED":1})

    def test_alias_pixel_and_prf_conflicts_cross_partition(self):
        a,b,c,d,e,f=[model(i,"reference" if i%2 else "validation",ra=20.*i,pixel=i) for i in range(1,7)]
        b["aliases"].append(alias(1,relation="POSSIBLE"))
        d["apertures"][0]["pixels"]=c["apertures"][0]["pixels"]
        f["apertures"][0]["members"].append(alias(5))
        out=self.execute([a,b,c,d,e,f],lambda db,p,pr:g.run_index(db,p,pr))
        self.assertEqual(out["counts"],{"CROSS_PARTITION_CONFLICT":6})
        for k in ("POSSIBLE_CATALOGUE_ALIAS","SHARED_PIXEL_IN_DECLARED_OBSERVATION_BLOCK","SHARED_APERTURE_SOURCE_KEY"):
            self.assertGreater(out["edge_counts"][k],0)

    def test_high_degree_no_neighbor_limit(self):
        rows=[{"token":"synthetic-"+str(i),"partition":"reference" if i<256 else "validation",
               "aliases":[alias(1234567890123456789)],"coverage":{}} for i in range(257)]
        out=self.execute(rows,lambda db,p,pr:g.run_index(db,p,pr,commit_rows=17))
        self.assertEqual(out["counts"],{"CROSS_PARTITION_CONFLICT":257})
        self.assertEqual(out["edge_counts"]["SHARED_RELEASE_QUALIFIED_IDENTIFIER"],256)

    def test_resume_and_changed_input_or_protocol(self):
        rows=[model(1,ra=25.,pixel=1),model(2,"validation",ra=50.,pixel=2)]
        def f(db,p,pr):
            self.assertEqual(g.run_index(db,p,pr,stop_after=1),{"status":"PARTIAL_INDEX_NOT_QUALIFIED"})
            changed=dict(pr);changed["comparison_epoch_tcb"]=2021.
            with self.assertRaises(ValueError):g.run_index(db,p,changed)
            raw=p.read_bytes();p.write_bytes(raw+b" ")
            with self.assertRaises(ValueError):g.run_index(db,p,pr)
            p.write_bytes(raw)
            result=g.run_index(db,p,pr)
            self.assertEqual(result,g.run_index(db,p,pr))
            self.assertEqual(result,g.run_index(db.with_name("fresh.sqlite"),p,pr))
        self.execute(rows,f)

    def test_completed_graph_tamper_fails(self):
        rows=[model(1,ra=25.,pixel=1),model(2,"validation",ra=50.,pixel=2)]
        def f(db,p,pr):
            g.run_index(db,p,pr)
            with sqlite3.connect(db) as con:con.execute("INSERT INTO edge VALUES(1,2,'TAMPER')")
            with self.assertRaises(ValueError):g.run_index(db,p,pr)
        self.execute(rows,f)

if __name__=="__main__":unittest.main()
