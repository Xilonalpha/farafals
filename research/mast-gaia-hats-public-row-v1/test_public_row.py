import io,sys,time,unittest,unittest.mock as mock
import pyarrow as pa,pyarrow.parquet as pq
import yaml
import public_row as q
h=q.h
def write(rows,schema,leaf):
    s=pa.BufferOutputStream();pq.write_table(pa.Table.from_pylist(rows,schema=schema),s,row_group_size=1)
    data=s.getvalue().to_pybytes();md=pq.read_metadata(pa.BufferReader(data));md.set_file_path(leaf)
    out=pa.BufferOutputStream();pq.write_metadata(schema,out,metadata_collector=[md])
    return data,out.getvalue().to_pybytes()
def fixture():
    index_schema=pa.schema([("source_id",pa.int64()),("Norder",pa.int64()),("Npix",pa.int64())])
    ir=[{"source_id":q.ID-1,"Norder":1,"Npix":2},{"source_id":q.ID,"Norder":1,"Npix":2},{"source_id":q.ID+1,"Norder":1,"Npix":2}]
    il="part.0.parquet";data,meta=write(ir,index_schema,il)
    paths={q.INDEX+il:data,q.INDEX+"_metadata":meta}
    items=[];fields=[];r={}
    for n in h.FIELDS:
        t=h.expected_type(n);fields.append(pa.field(n,t))
        item={"name":n}
        if n in h.EXTRA:item["unit"]="'electron'.s**-1"
        elif h.units(n)!=h.DIM:item["unit"]=sorted(h.units(n))[0]
        if pa.types.is_floating(t):r[n]=1.0
        elif pa.types.is_integer(t):r[n]=1
        elif pa.types.is_boolean(t):r[n]=False
        else:r[n]=""
        items.append(item)
    r.update(source_id=q.ID,designation=f"Gaia DR3 {q.ID}",ref_epoch=2016.0,astrometric_params_solved=95,
             radial_velocity=None,radial_velocity_error=None)
    r.update({n:0.0 for n in h.CORRS})
    s=pa.schema(fields,metadata={b"table_meta_yaml":yaml.safe_dump({"datatype":items}).encode()})
    leaf="Norder=1/Dir=0/Npix=2.parquet"
    data,meta=write([dict(r,source_id=q.ID-1),r,dict(r,source_id=q.ID+1)],s,leaf)
    paths[q.MAIN+leaf]=data;paths[q.MAIN+"_metadata"]=meta
    return paths,s,r
class Fake:
    def __init__(self,paths):self.paths=paths;self.used=0;self.requests=0;self.calls=[]
    def get(self,path,start,stop=None,identity=None):
        data=self.paths[path];ident=(len(data),'"'+"a"*32+'"')
        if identity is not None:assert identity==ident
        out=data[-8:] if stop is None else data[start:stop+1]
        self.used+=len(out);self.requests+=1;self.calls.append((path,start,stop))
        return out,ident
class T(unittest.TestCase):
    def test_actual_arrow_index_leaf_projection(self):
        paths,s,r=fixture();t=Fake(paths)
        result=q.conduct(t)
        self.assertEqual(result["public_example_rows"],1)
        self.assertEqual(result["radial_velocity_pair"],"NULL")
        self.assertTrue(result["covariance_5x5_positive_definite"])
        self.assertEqual(result["selected_row_sha256"],h.sha(__import__("json").dumps(r,sort_keys=True,allow_nan=False).encode()))
        self.assertTrue(all(not(a==0 and b==len(paths[path])-1) for path,a,b in t.calls))
        self.assertGreater(t.requests,6)
    def test_wrong_unit_and_covariance(self):
        paths,s,r=fixture()
        self.assertTrue(q.source_schema(s))
        y=yaml.safe_load(s.metadata[b"table_meta_yaml"])
        for x in y["datatype"]:
            if x["name"]=="phot_g_mean_flux":x["unit"]="k'electron'.s**-1"
        with self.assertRaises(h.Fail):q.source_schema(s.with_metadata({b"table_meta_yaml":yaml.safe_dump(y).encode()}))
        for bad in (dict(r,ra_dec_corr=2.0),dict(r,radial_velocity=1.0),dict(r,source_id=q.ID-1)):
            with self.assertRaises(h.Fail):q.check_row(bad)
    def test_budget_paths_missing_stats(self):
        t=q.Transport();t.used=q.CAP-7
        with mock.patch.object(q.http.client,"HTTPSConnection") as ctor:
            with self.assertRaises(h.Fail):t.get(q.INDEX+"_metadata",-8)
            ctor.assert_not_called()
        for bad in ("../part.parquet","https://other/a.parquet","a%2fb.parquet","a.parquet?x=1"):
            with self.assertRaises(h.Fail):q.safe_path(bad)
        s=pa.BufferOutputStream();pq.write_table(pa.table({"source_id":pa.array([q.ID])}),s,write_statistics=False)
        md=pq.read_metadata(pa.BufferReader(s.getvalue()))
        with self.assertRaises(h.Fail):q.candidate(md.row_group(0))
    def test_strict_http_range_and_if_match(self):
        for status,headers in [(200,[]),(206,[("Content-Range","bytes 0-7/20"),("Content-Length","8"),("ETag",'"'+"a"*32+'"')]),
            (206,[("Content-Range","bytes 12-19/20"),("Content-Length","8"),("ETag",'"'+"b"*32+'"')])]:
            c=mock.Mock();r=mock.Mock(status=status);r.getheaders.return_value=headers;r.read.return_value=b"12345678";c.getresponse.return_value=r
            with mock.patch.object(q.http.client,"HTTPSConnection",return_value=c):
                with self.assertRaises(h.Fail):q.Transport().get(q.INDEX+"_metadata",12,19,(20,'"'+"a"*32+'"'))
                c.request.assert_called_once();c.close.assert_called_once();r.read.assert_not_called()
        c=mock.Mock();r=mock.Mock(status=206);r.getheaders.return_value=[("Content-Range","bytes 12-19/20"),("Content-Length","8"),("ETag",'"'+"a"*32+'"')];r.read.return_value=b"12345678";c.getresponse.return_value=r
        with mock.patch.object(q.http.client,"HTTPSConnection",return_value=c):
            self.assertEqual(q.Transport().get(q.INDEX+"_metadata",12,19,(20,'"'+"a"*32+'"'))[0],b"12345678")
            self.assertEqual(c.request.call_args.kwargs["headers"]["If-Match"],'"'+"a"*32+'"')
if __name__=="__main__":
    def audit(event,args):
        if event.startswith(("socket.","subprocess.","os.system","os.exec","os.spawn")):raise RuntimeError("SYNTHETIC_NO_IO")
    sys.addaudithook(audit);unittest.main()
