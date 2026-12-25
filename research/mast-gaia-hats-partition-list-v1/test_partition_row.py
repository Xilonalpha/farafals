import sys,time,unittest,unittest.mock as mock,urllib.parse,xml.etree.ElementTree as ET
import partition_row as z
import test_public_row as original_tests
q=z.q;h=q.h;ETAG='"'+"a"*32+'"'
def xml(prefix,items,token=None,nxt=None):
    e=ET.Element(z.NS+"ListBucketResult")
    def add(parent,key,v):ET.SubElement(parent,z.NS+key).text=str(v)
    for k,v in (("Name","stpubdata"),("Prefix",urllib.parse.quote(prefix,safe="")),("MaxKeys",1000),
                ("EncodingType","url"),("KeyCount",len(items)),("IsTruncated","true" if nxt else "false")):add(e,k,v)
    if token:add(e,"ContinuationToken",token)
    if nxt:add(e,"NextContinuationToken",nxt)
    for key,size in items:
        c=ET.SubElement(e,z.NS+"Contents")
        add(c,"Key",urllib.parse.quote(key,safe=""));add(c,"ETag",ETAG);add(c,"Size",size)
    return ET.tostring(e)
class Fake(z.ListedTransport):
    def __init__(self):super().__init__();self.paths,_,_=original_tests.fixture();self.calls=[]
    def get(self,path,start,stop=None,identity=None):
        data=self.paths[path];ident=(len(data),ETAG)
        if path.startswith(q.MAIN):
            assert path in self.listed and self.listed[path]==ident
        if identity is not None:assert identity==ident
        raw=data[-8:] if stop is None else data[start:stop+1]
        self.used+=len(raw);self.requests+=1;self.calls.append(path)
        return raw,ident
    def list_page(self,prefix,token):
        assert token is None and prefix in self.allowed
        items=[(k.lstrip("/"),len(v)) for k,v in self.paths.items() if k.lstrip("/").startswith(prefix)]
        self.requests+=1
        return z.parse_page(xml(prefix,items),prefix,token)
class T(unittest.TestCase):
    def test_native_arrow_exact_index_listing_and_leaf(self):
        t=Fake();events=[];r=z.conduct(t,events.append)
        self.assertEqual(r["public_example_rows"],1);self.assertEqual(r["radial_velocity_pair"],"NULL")
        self.assertEqual([x["stage"] for x in events],["INDEX_MAPPING_VERIFIED","PARTITION_LIST_COMPLETE"])
        self.assertEqual(events[0]["Npix"],2);self.assertEqual(events[1]["listed_objects"],1)
        self.assertNotIn(q.MAIN+"_metadata",t.calls);self.assertFalse(r["main_global_metadata_requested"])
        self.assertGreater(t.decompressed,0)
    def test_mapping_and_listing_persist_before_leaf_failure(self):
        t=Fake();events=[]
        orig=t.get
        def get(path,*a,**kw):
            if path.startswith(q.MAIN):raise h.Fail("SYNTHETIC_LATE_FAILURE")
            return orig(path,*a,**kw)
        t.get=get
        with self.assertRaises(h.Fail):z.conduct(t,events.append)
        self.assertEqual([x["stage"] for x in events],["INDEX_MAPPING_VERIFIED","PARTITION_LIST_COMPLETE"])
    def test_pagination_boundaries_duplicates_and_layout(self):
        base=q.MAIN.lstrip("/")+"Norder=1/Dir=0/Npix=2"
        f1=base+"/a.parquet";f2=base+"/b.parquet"
        def pages(prefix,token):
            if prefix.endswith(".parquet"):return z.parse_page(xml(prefix,[]),prefix,token)
            return z.parse_page(xml(prefix,[(f1,12)],None,"next") if token is None else xml(prefix,[(f2,13)],"next"),prefix,token)
        t=z.ListedTransport();t.list_page=pages
        self.assertEqual(len(z.list_partition(t,1,2)),2)
        def duplicate(prefix,token):
            if prefix.endswith(".parquet"):return [],None
            return z.parse_page(xml(prefix,[(f1,12)],token,"next" if token is None else None),prefix,token)
        t.list_page=duplicate
        with self.assertRaises(h.Fail):z.list_partition(t,1,2)
        def both(prefix,token):return z.parse_page(xml(prefix,[(prefix if prefix.endswith(".parquet") else f1,12)]),prefix,token)
        t.list_page=both
        with self.assertRaises(h.Fail):z.list_partition(t,1,2)
        for key in (base+".parquet.evil",base+"0.parquet",base+"/../x.parquet"):
            pref=base+".parquet" if not "/.." in key else base+"/"
            with self.assertRaises(h.Fail):z.parse_page(xml(pref,[(key,12)]),pref,None)
    def test_bounded_http_and_listing_revision(self):
        t=z.ListedTransport();prefix=q.MAIN.lstrip("/")+"Norder=1/Dir=0/Npix=2.parquet";t.allowed={prefix}
        raw=xml(prefix,[(prefix,123)])
        for framing in ([("Content-Length",str(len(raw)))],[("Transfer-Encoding","chunked")]):
            c=mock.Mock();r=mock.Mock(status=200);r.getheaders.return_value=framing;r.read.return_value=raw;c.getresponse.return_value=r
            with mock.patch.object(z.http.client,"HTTPSConnection",return_value=c):
                entries,token=t.list_page(prefix,None);self.assertEqual(len(entries),1);self.assertIsNone(token)
                c.request.assert_called_once();c.close.assert_called_once()
        self.assertEqual(t.used,2*len(raw))
        c=mock.Mock();r=mock.Mock(status=200);r.getheaders.return_value=[("Content-Length",str(z.PAGE_CAP+1))];c.getresponse.return_value=r
        with mock.patch.object(z.http.client,"HTTPSConnection",return_value=c):
            with self.assertRaises(h.Fail):t.list_page(prefix,None)
            r.read.assert_not_called()
        path="/"+prefix;t.listed={path:(123,ETAG)}
        with mock.patch.object(q.Transport,"get",return_value=(b"abcd",(123,ETAG))) as read:
            t.get(path,-8);read.assert_called_once_with(path,-8,None,(123,ETAG))
            with self.assertRaises(h.Fail):t.get(q.MAIN+"_metadata",-8)
            with self.assertRaises(h.Fail):t.get(path,0,3,(123,'"'+32*"b"+'"'))
    def test_malformed_listing_and_aggregate_decompression(self):
        pref=q.MAIN.lstrip("/")+"Norder=1/Dir=0/Npix=2/"
        good=xml(pref,[(pref+"a.parquet",12)])
        for bad in (good.replace(b">1<",b">2<",1),b"<!DOCTYPE x>"+good,
                    xml(pref,[(pref+"a.parquet",12)],"wrong"),
                    xml(pref,[],None,"loop")):
            with self.assertRaises(h.Fail):z.parse_page(bad,pref,None)
        t=Fake();t.decompressed=q.MEM
        with self.assertRaises(h.Fail):z.index_lookup(t)
if __name__=="__main__":
    def audit(event,args):
        if event.startswith(("socket.","subprocess.","os.system","os.exec","os.spawn")):raise RuntimeError("SYNTHETIC_NO_IO")
    sys.addaudithook(audit);unittest.main()
