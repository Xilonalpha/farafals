import io, json, unittest, unittest.mock as mock
import pyarrow as pa,pyarrow.parquet as pq
import yaml
import hats_schema as h
import one_shot_guard as g
import os

def schema(unit_mode="all",drop=None,replace=None,dup=False,yaml_raw=None):
    fields=[pa.field("_healpix_29",pa.int64())]
    items=[]
    for name in h.FIELDS:
        if name==drop: continue
        t=h.expected_type(name) if replace is None or replace[0]!=name else replace[1]
        fields.append(pa.field(name,t))
        item={"name":name}
        if unit_mode=="all" and h.units(name)!=h.DIM:
            item["unit"]=sorted(h.units(name))[0]
        if unit_mode=="wrong" and name=="ra":item["unit"]="arcsec"
        items.append(item)
    while len(fields)<153:fields.append(pa.field("unused_"+str(len(fields)),pa.int32()))
    if dup:fields[-1]=fields[1]
    return pa.schema(fields,metadata={b"table_meta_yaml":yaml.safe_dump({"datatype":items}).encode() if yaml_raw is None else yaml_raw})

def meta(*args,**kwargs):
    out=pa.BufferOutputStream();pq.write_metadata(schema(*args,**kwargs),out)
    return out.getvalue().to_pybytes()

class T(unittest.TestCase):
    def assertFail(self,code,raw):
        with self.assertRaises(h.Fail) as exc:h.schema_proof(raw)
        self.assertEqual(str(exc.exception),code)
    def test_exact_schema(self):
        r=h.schema_proof(meta())
        self.assertEqual(r["dr3_required_verified"],31)
        self.assertEqual(r["extra_flux_fields_verified"],2)
        self.assertEqual(r["columns"],153)
        self.assertTrue(r["all_physical_units_embedded"])
        self.assertFalse(r["source_query_permitted"])
        self.assertEqual(r["source_rows"],0)
    def test_missing_units_not_verified(self):
        r=h.schema_proof(meta("none"))
        self.assertEqual(r["embedded_unit_declared_fields"],0)
        self.assertFalse(r["all_physical_units_embedded"])
        self.assertFalse(r["source_query_permitted"])
    def test_mismatch_and_duplicates(self):
        self.assertFail("FIELD_MISSING",meta(drop="ra_pmra_corr"))
        self.assertFail("FIELD_TYPE",meta(replace=("source_id",pa.uint64())))
        self.assertFail("FIELD_TYPE",meta(replace=("source_id",pa.float64())))
        self.assertFail("FIELD_TYPE",meta(replace=("pmra_pmdec_corr",pa.float64())))
        self.assertFail("SCHEMA_DUPLICATE",meta(dup=True))
        self.assertFail("UNIT_CONFLICT",meta("wrong"))
    def test_yaml_strict(self):
        self.assertFail("YAML_DUPLICATE_OR_KEY",meta(yaml_raw=b"datatype: []\ndatatype: []\n"))
        self.assertFail("YAML_DECLARATIONS",meta(yaml_raw=b"datatype: [{name: ra}, {name: ra}]\n"))
        self.assertFail("YAML_ALIAS_OR_SIZE",meta(yaml_raw=b"datatype: [&a {name: ra}, *a]\n"))
    def test_footer_and_actual_rows(self):
        x=meta()
        self.assertFail("PARQUET_MAGIC",x[:-1]+b"0")
        self.assertFail("PARQUET_FOOTER_EXTENT",x[:4]+b"EXTRA"+x[4:])
        self.assertFail("PARQUET_MAGIC",x[:-8])
        out=pa.BufferOutputStream();pq.write_table(pa.table({"source_id":pa.array([42],type=pa.int64())}),out)
        self.assertFail("PARQUET_FOOTER_EXTENT",out.getvalue().to_pybytes())
    def test_one_fetch_valid(self):
        raw=meta()
        c=mock.Mock();r=mock.Mock(status=200)
        r.getheaders.return_value=[("Content-Length",str(len(raw))),("ETag",'"'+"a"*32+'"')]
        r.read.return_value=raw;c.getresponse.return_value=r
        with mock.patch.object(h.http.client,"HTTPSConnection",return_value=c) as ctor:
            got=h.fetch_once()
            self.assertEqual(got[0],raw)
            self.assertEqual(ctor.call_count,1)
            c.request.assert_called_once_with("GET",h.PATH,headers={"Accept-Encoding":"identity","User-Agent":"SINTESYS-static-schema-proof/1"})
            r.read.assert_called_once_with(len(raw))
            c.close.assert_called_once()
    def test_transport_stop(self):
        raw=meta()
        for status,headers,code in [(302,[],"HTTP_STATUS"),(429,[],"HTTP_STATUS"),
          (200,[("Content-Length",str(h.CAP+1))],"HTTP_BUDGET"),
          (200,[("Content-Length","99"),("Content-Length","99")],"HTTP_DUPLICATE_HEADER"),
          (200,[("Content-Length","99"),("Transfer-Encoding","chunked")],"HTTP_ENCODING"),
          (200,[("Content-Length","99")],"HTTP_ETAG"),
          (200,[("Content-Length",str(len(raw)+1)),("ETag",'"'+"a"*32+'"')],"HTTP_TRUNCATED")]:
            c=mock.Mock();r=mock.Mock(status=status)
            c.getresponse.return_value=r;r.getheaders.return_value=headers;r.read.return_value=raw
            with mock.patch.object(h.http.client,"HTTPSConnection",return_value=c),self.assertRaises(h.Fail) as exc:
                h.fetch_once()
            self.assertEqual(str(exc.exception),code);c.request.assert_called_once();c.close.assert_called_once()
            if code!="HTTP_TRUNCATED":r.read.assert_not_called()

    def test_marker_guard(self):
        before="1"*40;head="2"*40
        manifest=b"synthetic manifest"
        m={"synthetic_sha":before,"synthetic_run_id":11,"synthetic_workflow_id":12,"manifest_sha256":h.sha(manifest)}
        env={"GITHUB_SHA":head,"GITHUB_REF":"refs/heads/research-calibration-prospective","GITHUB_REPOSITORY":"Xilonalpha/farafals",
             "GITHUB_EVENT_NAME":"push","GITHUB_RUN_ATTEMPT":"1","GITHUB_EVENT_PATH":"event"}
        event={"before":before,"after":head,"ref":env["GITHUB_REF"],"forced":False,"commits":[{"id":head}]}
        def go(event,delta,parent):
            def git(*args):
                if args[0]=="rev-parse":return head
                if args[0]=="show":return parent
                if args[0]=="diff":return delta
                if args[0]=="ls-tree":return ""
                raise AssertionError("unexpected Git call")
            def read_text(p):return json.dumps(event if str(p)=="event" else m)
            with mock.patch.dict(os.environ,env,clear=True),mock.patch.object(g,"git",side_effect=git), \
                 mock.patch.object(g.pathlib.Path,"read_text",autospec=True,side_effect=read_text), \
                 mock.patch.object(g.pathlib.Path,"read_bytes",return_value=manifest),mock.patch("builtins.print"):
                g.main()
        go(event,"A\t"+g.P,before)
        for e,d,p in [(dict(event,forced=True),"A\t"+g.P,before),(dict(event,commits=[]),"A\t"+g.P,before),
                      (event,"M\t"+g.P,before),(event,"A\t"+g.P+"\nA\tother",before),(event,"A\t"+g.P,"1"*40+" "+"3"*40)]:
            with self.assertRaises(ValueError):go(e,d,p)

if __name__=="__main__":unittest.main()
