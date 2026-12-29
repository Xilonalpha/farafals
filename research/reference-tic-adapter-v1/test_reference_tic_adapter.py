import tempfile, pathlib, unittest, copy, zipfile
import cohort_gate as g
import reference_tic_adapter as a

H="a"*64
def fixture():
    fields=[{"name":k,"type":("string" if k in ("ID","version","GAIA","disposition","duplicate_id","POSflag","PMflag")
                             else "int" if k=="KIC" else "float")} for k in a.REQUIRED]
    fields += [{"name":"unused"+str(i),"type":"float"} for i in range(125-len(fields))]
    def row(i):
        d={x["name"]:None for x in fields}
        d.update(ID=i,version="20190415",GAIA=str(2**53+i),KIC=i,ra=25.,dec=15.,pmRA=0.,pmDEC=0.)
        return d
    rows=[row(i) for i in range(1,201)]
    rows[0]["duplicate_id"]="2";rows[0]["disposition"]="DUPLICATE"
    response={"status":"COMPLETE","data":rows,"fields":fields,"paging":{"page":1,"pageSize":500,"pagesFiltered":1,
        "rows":200,"rowsFiltered":200,"rowsTotal":200}}
    request={"service":a.SERVICE,"format":"json","pagesize":500,"page":1,"params":{
       "columns":"ID,version,GAIA,ra,dec,pmRA,pmDEC,contratio,disposition,Tmag","filters":[{"paramName":"ID","values":list(range(1,201))}]}}
    receipt={"role":"REFERENCE","page":0,"requested":200,"http_exit":0,"status":"COMPLETE",
       "missing":[],"rows":200,"unique":200,"endpoint":"https://mast.stsci.edu/api/v0/invoke"}
    return request,response,receipt

class AdapterTest(unittest.TestCase):
    def test_exact_page_scope_and_integer_aliases(self):
        req,res,rec=fixture()
        rows,ids,schema=a.verify_page(req,res,rec,0)
        self.assertEqual(len(ids),200)
        d=a.row_to_decl(rows[0],H,H,H,0,0)
        self.assertEqual(d["aliases"][1]["identifier"],str(2**53+1))
        self.assertTrue(all(x=="UNRESOLVED" for x in d["coverage"].values()))
        self.assertIsNone(d["astrometry"]);self.assertEqual(d["apertures"],[])
        self.assertEqual(d["source_catalog_metadata"]["declared_catalog_coordinates_not_gaia_solution"]["pmRA"],0.)
        self.assertFalse(d["source_catalog_metadata"]["epic_field_available"])

    def test_reject_protected_role_and_wrong_schema_counts(self):
        req,res,rec=fixture()
        bad=copy.deepcopy(rec);bad["role"]="VALIDATION"
        with self.assertRaises(ValueError):a.verify_page(req,res,bad,0)
        bad=copy.deepcopy(req);bad["params"]["filters"][0]["values"][1]=1
        with self.assertRaises(ValueError):a.verify_page(bad,res,rec,0)
        bad=copy.deepcopy(res);bad["paging"]["pagesFiltered"]=2
        with self.assertRaises(ValueError):a.verify_page(req,bad,rec,0)
        bad=copy.deepcopy(res);bad["fields"][0]["type"]="float"
        with self.assertRaises(ValueError):a.verify_page(req,bad,rec,0)
        bad=copy.deepcopy(res);bad["data"][0]["ID"]=999
        with self.assertRaises(ValueError):a.verify_page(req,bad,rec,0)
        bad=copy.deepcopy(res["data"][0]);bad["GAIA"]=float(2**53)
        with self.assertRaises(ValueError):a.row_to_decl(bad,H,H,H,0,0)

    def test_exact_archive_no_replace_and_scope_integrity(self):
        req,res,rec=fixture()
        base="processing/catalog/REFERENCE-000"
        raw_res=g.canonical(res);rec["sha256"]=g.sha(raw_res)
        payload={base+".json":raw_res,base+".request.json":g.canonical(req),base+".receipt.json":g.canonical(rec)}
        def write(p,extra=None):
            with zipfile.ZipFile(p,"w") as z:
                for k,v in payload.items():z.writestr(k,v)
                z.writestr("SHA256SUMS.txt","".join(g.sha(v)+"  "+k+"\n" for k,v in payload.items()))
                if extra:z.writestr(extra,b"")
            return g.sha(p.read_bytes())
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d)/"synthetic.zip";o=pathlib.Path(d)/"decl.ndjson"
            digest=write(p)
            r=a.adapt(p,digest,o,1,200)
            self.assertEqual(r["targets"],200)
            self.assertEqual(r["metadata_counts"]["duplicate_id_present"],1)
            self.assertEqual(r["gaia_dr2_distinct"],200)
            self.assertEqual(r["derived_ndjson_sha256"],g.sha(o.read_bytes()))
            self.assertFalse(r["scientific_independence_proven"])
            with self.assertRaises(ValueError):a.adapt(p,digest,o,1,200)
            with self.assertRaises(ValueError):a.adapt(p,H,o.with_name("wrong.ndjson"),1,200)
            other=p.with_name("extra.zip");extra=write(other,"processing/catalog/VALIDATION-000.json")
            with self.assertRaises(ValueError):a.adapt(other,extra,o.with_name("extra.ndjson"),1,200)
if __name__=="__main__":unittest.main()
