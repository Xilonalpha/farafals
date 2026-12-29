import base64,json,math,struct,unittest,os,pathlib,tempfile,hashlib
from unittest.mock import patch
import public_gaia_proof as g
D=2**53+123;E=D+9;F=D+11

def field(name,typ,unit="",size="1"):
    return {"name":name,"datatype":typ,**({"unit":unit} if unit else {}),**({"arraysize":size} if size!="1" else {})}

def schema_field(name,original=None):
    original=original or name
    types,units=g.expectation(original)
    order=("LONG","DOUBLE","FLOAT","INT","BOOLEAN","CHAR")
    typ=next(t.lower() for t in order if t in types)
    unit=sorted(units)[0] if "" not in units else ""
    return field(name,typ,unit,"*" if typ=="char" else "1")

def xml(fields,rows=None,binary=None,trailing=None):
    fs="".join("<FIELD "+" ".join(f'{k}="{v}"' for k,v in x.items())+"/>" for x in fields)
    if binary is None:
        data="<TABLEDATA>"+"".join("<TR>"+"".join("<TD>"+("" if v is None else str(v))+"</TD>" for v in row)+"</TR>" for row in rows)+"</TABLEDATA>"
    else:data='<BINARY2><STREAM encoding="base64">'+base64.b64encode(binary).decode()+'</STREAM></BINARY2>'
    return ('<VOTABLE xmlns="http://www.ivoa.net/xml/VOTable/v1.3"><RESOURCE type="results">'
        '<INFO name="QUERY_STATUS" value="OK"/><TABLE>'+fs+'<DATA>'+data+'</DATA></TABLE>'+
        (f'<INFO name="QUERY_STATUS" value="{trailing}"/>' if trailing else "")+'</RESOURCE></VOTABLE>').encode()

def mock_tic():
    return {"status":"COMPLETE","paging":{"pagesFiltered":1,"rowsFiltered":1,"rows":1},
        "fields":[{"name":"ID","type":"string"},{"name":"version","type":"string"},{"name":"GAIA","type":"string"}],
        "data":[{"ID":g.TIC,"version":"20190415","GAIA":str(D),"disposition":None,"duplicate_id":None}]}

def source(k):
    s={name:None for name in g.SOURCE}
    s.update(source_id=k,solution_id=1234,designation="Gaia DR3 "+str(k),ref_epoch=2016.,
        ra=123.,dec=30.,parallax=10.,pmra=100.,pmdec=20.,
        astrometric_params_solved=31,radial_velocity=10.,radial_velocity_error=1.,
        ruwe=1.1,duplicated_source=False,non_single_star=0,phot_g_mean_mag=10.)
    for name in g.PARAMS:s[name+"_error"]=0.1
    for name in g.CORRS:s[name]=0.
    return s
def bridge(k):
    s=source(k)
    a=s["ra"]-0.5*s["pmra"]/3600000/math.cos(math.radians(s["dec"]))
    d=s["dec"]-0.5*s["pmdec"]/3600000
    return {"dr2_source_id":D,"dr3_source_id":k,"angular_distance":0.,
        "magnitude_difference":0.,"proper_motion_propagation":True,"dr2_ra":a,"dr2_dec":d,
        "dr2_ref_epoch":2015.5,"dr2_phot_g_mean_mag":10.}

def as_xml(rows,fields):
    vals=[[row[f["name"]] for f in fields] for row in rows]
    return xml(fields,vals)

class ProofTest(unittest.TestCase):
    def test_exact_tic_role_id(self):
        obj=mock_tic()
        self.assertEqual(g.tic_reference(json.dumps(obj).encode()),(D,False))
        obj["data"][0]["GAIA"]=float(D)
        with self.assertRaises(g.Gate):g.tic_reference(json.dumps(obj).encode())
        obj=mock_tic();obj["data"][0]["ID"]=1
        with self.assertRaises(g.Gate):g.tic_reference(json.dumps(obj).encode())
        obj=mock_tic();obj["paging"]["rowsFiltered"]=2
        with self.assertRaises(g.Gate):g.tic_reference(json.dumps(obj).encode())
        obj=mock_tic();obj["fields"].append(dict(obj["fields"][0]))
        with self.assertRaises(g.Gate):g.tic_reference(json.dumps(obj).encode())

    def test_tabledata_binary2_exact_long_and_null(self):
        fields=[field("id","long"),field("name","char",size="*"),field("val","double"),field("flag","boolean")]
        expected=[{"id":D,"name":"tag","val":None,"flag":True}]
        td=xml(fields,[[D,"tag",None,"T"]])
        self.assertEqual(g.votable(td,["id","name","val","flag"])[0],expected)
        # Null third cell still carries eight serialized bytes.
        b=bytes([0x20])+struct.pack(">qi",D,3)+b"tag"+struct.pack(">d",123.45)+b"T"
        self.assertEqual(g.votable(xml(fields,binary=b),["id","name","val","flag"])[0],expected)
        with self.assertRaises(g.Gate):g.votable(xml(fields,binary=b[:-1]),["id","name","val","flag"])
        with self.assertRaises(g.Gate):g.votable(xml(fields,[[D,"tag",None,"T"]],trailing="OVERFLOW"),["id","name","val","flag"])
        with self.assertRaises(g.Gate):g.votable(b"<!DOCTYPE x><x/>",["id"])
        for bad in (td.replace(b"</TABLEDATA>",b"<EXTRA/></TABLEDATA>"),
                    td.replace(b"</TR>",b"<EXTRA/></TR>"),
                    td.replace(b"<TD>tag</TD>",b"<TD><EXTRA/></TD>")):
            with self.assertRaises(g.Gate):g.votable(bad,["id","name","val","flag"])

    def test_exact_metadata_units_and_release(self):
        rows=[{"table_name":t,"column_name":n,"datatype":schema_field(n)["datatype"],
               "unit":schema_field(n).get("unit")} for t,ns in g.TABLES.items() for n in ns]
        g.metadata(rows)
        with self.assertRaises(g.Gate):g.metadata(rows[:-1])
        bad=[dict(x) for x in rows];bad[0]["table_name"]="gaiadr4.gaia_source"
        with self.assertRaises(g.Gate):g.metadata(bad)
        bad=[dict(x) for x in rows];bad[0]["datatype"]="double"
        with self.assertRaises(g.Gate):g.metadata(bad)
        bad=[dict(x) for x in rows];bad[1]["unit"]="rad"
        with self.assertRaises(g.Gate):g.metadata(bad)

    def test_bridge_count_all_candidates_and_no_source(self):
        bf={k:schema_field(k,{"dr2_ra":"ra","dr2_dec":"dec","dr2_ref_epoch":"ref_epoch","dr2_phot_g_mean_mag":"phot_g_mean_mag"}.get(k,k)) for k in g.BRIDGE_NAMES}
        cf={"dr2_source_id":schema_field("dr2_source_id"),"candidate_count":schema_field("candidate_count")}
        self.assertEqual(g.count_result([{"dr2_source_id":D,"candidate_count":2}],cf,D),2)
        r=[bridge(E),bridge(F)];self.assertEqual(g.bridge_result(r,bf,D,2),r)
        with self.assertRaises(g.Gate):g.bridge_result(r[:1],bf,D,2)
        with self.assertRaises(g.Gate):g.bridge_result([r[0],r[0]],bf,D,2)
        missing=dict(r[0]);missing.update(dr3_source_id=None,angular_distance=None,magnitude_difference=None,proper_motion_propagation=None)
        self.assertEqual(g.bridge_result([missing],bf,D,0),[])
        sf={k:schema_field(k) for k in g.SOURCE}
        self.assertEqual(set(g.source_result([source(E),source(F)],sf,r)),{E,F})
        with self.assertRaises(g.Gate):g.source_result([source(E)],sf,r)
        bad=source(F);bad["designation"]="Gaia DR3 1"
        with self.assertRaises(g.Gate):g.source_result([source(E),bad],sf,r)

    def test_covariance_and_epoch_diagnostic_not_exclusivity(self):
        s=source(E);r=bridge(E)
        self.assertTrue(g.covariance_valid(s))
        self.assertAlmostEqual(g.relation_delta_mas(r,s),0.,delta=1e-5)
        s["ra_dec_corr"]=1.
        self.assertFalse(g.covariance_valid(s))
        s=source(E);s["pmra_error"]=None
        self.assertFalse(g.covariance_valid(s))
        s=source(E);s["pmra"]=None
        self.assertIsNone(g.relation_delta_mas(r,s))
        c=g.counters()
        self.assertFalse(c["source_exclusivity_proven"]);self.assertFalse(c["full_6d_covariance_verified"])
        self.assertIsNone(c["fap"]);self.assertIsNone(c["fpp"])

    def test_entire_mocked_fixed_fixture_chain(self):
        meta=[{"table_name":t,"column_name":n,"datatype":schema_field(n)["datatype"],"unit":schema_field(n).get("unit")} for t,ns in g.TABLES.items() for n in ns]
        mf=[field(k,"char",size="*") for k in ("table_name","column_name","datatype","unit")]
        cf=[schema_field("dr2_source_id"),schema_field("candidate_count")]
        bf=[schema_field(k,{"dr2_ra":"ra","dr2_dec":"dec","dr2_ref_epoch":"ref_epoch","dr2_phot_g_mean_mag":"phot_g_mean_mag"}.get(k,k)) for k in g.BRIDGE_NAMES]
        sf=[schema_field(k) for k in g.SOURCE]
        replies=[json.dumps(mock_tic()).encode(),as_xml(meta,mf),
                 as_xml([{"dr2_source_id":D,"candidate_count":2}],cf),
                 as_xml([bridge(E),bridge(F)],bf),as_xml([source(E),source(F)],sf)]
        def fake(endpoint,params,media,deadline,c):
            i=c["official_requests"];c["official_requests"]+=1
            self.assertEqual(endpoint,g.MAST if i==0 else g.ESA)
            if i==0:self.assertEqual(json.loads(params["request"])["params"]["filters"][0]["values"],[g.TIC])
            else:self.assertNotIn("TOP",params["QUERY"].upper())
            return replies[i]
        c=g.counters()
        with patch.object(g,"post",side_effect=fake):g.conduct(c,1.)
        self.assertEqual(c["official_requests"],5)
        self.assertEqual(c["candidate_count"],2);self.assertEqual(c["formal_5d_covariance_valid"],2)
        self.assertEqual(c["outcome"],"CANDIDATE_ROWS_AND_FORMAL_5D_COMPLETE")
        self.assertFalse(c["aperture_prf_membership_verified"]);self.assertFalse(c["source_exclusivity_proven"])
        self.assertIsNone(c["fap"])

    def test_exact_live_guard_rejects_extra_delta(self):
        with tempfile.TemporaryDirectory() as d:
            root=pathlib.Path(d);base=root/"research"/"public-gaia-source-proof-v1";base.mkdir(parents=True)
            manifest=base/"SHA256SUMS.txt";manifest.write_text("synthetic")
            parent="a"*40;head="b"*40
            marker=base/"LIVE-ONCE.json"
            marker.write_text(json.dumps({"synthetic_sha":parent,"synthetic_run_id":1,"synthetic_workflow_id":2,
                "manifest_sha256":hashlib.sha256(manifest.read_bytes()).hexdigest()}))
            event=root/"event.json";event.write_text(json.dumps({"before":parent,"after":head,
                "ref":"refs/heads/research-calibration-prospective","forced":False,"commits":[{"id":head}]}))
            env={"GITHUB_REF":"refs/heads/research-calibration-prospective","GITHUB_REPOSITORY":"Xilonalpha/farafals",
                "GITHUB_RUN_ATTEMPT":"1","GITHUB_EVENT_NAME":"push","GITHUB_SHA":head,"GITHUB_EVENT_PATH":str(event)}
            delta=("A\t"+str(marker.relative_to(root))+"\n").encode()
            def git(*args):
                if args[0]=="rev-parse":return (head+"\n").encode()
                if args[0]=="cat-file":return ("tree "+("c"*40)+"\nparent "+parent+"\n\nx").encode()
                if args[0]=="diff":return delta
                raise AssertionError("unexpected git")
            with patch.dict(os.environ,env,clear=True),patch.object(g,"BASE",base),patch.object(g,"ROOT",root),patch.object(g,"git",side_effect=git):
                self.assertEqual(g.live_guard()["synthetic_sha"],parent)
                delta+=b"M\tother\n"
                with self.assertRaises(g.Gate):g.live_guard()
                delta=("A\t"+str(marker.relative_to(root))+"\n").encode()
                os.environ["GITHUB_RUN_ATTEMPT"]="2"
                with self.assertRaises(g.Gate):g.live_guard()

if __name__=="__main__":unittest.main()

