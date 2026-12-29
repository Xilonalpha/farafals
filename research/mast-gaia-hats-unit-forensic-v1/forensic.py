"""One target-free metadata-only forensic capture; original gate unchanged."""
import hashlib, json, os, pathlib, re, struct, sys
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/"mast-gaia-hats-schema-v1"))
import hats_schema as h
import pyarrow as pa
import pyarrow.parquet as pq

def metadata_only(raw):
    h.need(12<=len(raw)<=h.CAP and raw[:4]==b"PAR1" and raw[-4:]==b"PAR1","PARQUET_MAGIC")
    footer=struct.unpack("<I",raw[-8:-4])[0]
    h.need(footer>0 and footer==len(raw)-12,"PARQUET_FOOTER_EXTENT")
    try:
        p=pq.ParquetFile(pa.BufferReader(raw),pre_buffer=False,buffer_size=0,
            thrift_string_size_limit=h.CAP,thrift_container_size_limit=25000,
            page_checksum_verification=True,arrow_extensions_enabled=False)
        schema=p.schema_arrow; metadata=p.metadata
    except (ValueError,TypeError,OverflowError,pa.ArrowException):raise h.Fail("PARQUET_PARSE")
    h.need(metadata.num_rows==0 and metadata.num_row_groups==0,"NOT_METADATA_ONLY")
    return schema,footer

def atomic(path,raw):
    tmp=path.with_suffix(path.suffix+".partial")
    with tmp.open("xb") as f:
        f.write(raw);f.flush();os.fsync(f.fileno())
    os.link(tmp,path);tmp.unlink()
    d=os.open(path.parent,os.O_RDONLY)
    try:os.fsync(d)
    finally:os.close(d)
    h.need(path.read_bytes()==raw,"CUSTODY_READBACK")

def label(raw):
    result={"sha256":h.sha(raw),"bytes":len(raw)}
    try:s=raw.decode("ascii")
    except UnicodeError:return dict(result,text_status="NON_ASCII")
    if len(raw)<=64 and re.fullmatch(r"[A-Za-z0-9 .*/^_()+'-]*",s) and not re.search(r"[0-9]{13,}",s):
        return dict(result,text_status="BOUNDED_ASCII",unit=s)
    return dict(result,text_status="REDACTED")

def diagnostic(schema):
    h.need(len(schema.names)==len(set(schema.names)),"SCHEMA_DUPLICATE")
    found=h.yaml_declarations((schema.metadata or {}).get(b"table_meta_yaml"))
    results=[]
    for name in h.FIELDS:
        if name not in schema.names:
            results.append({"field":name,"status":"FIELD_MISSING"});continue
        field=schema.field(name);item=found.get(name)
        entry={"field":name,"type_matches":field.type==h.expected_type(name),"declarations":[]}
        for key in (b"unit",b"units"):
            if field.metadata is not None and key in field.metadata:
                entry["declarations"].append(dict(label(field.metadata[key]),origin="ARROW_"+key.decode()))
        if item is not None and "unit" in item and item["unit"] is not None:
            v=item["unit"]
            if isinstance(v,str):entry["declarations"].append(dict(label(v.encode("utf-8")),origin="YAML"))
            else:entry["declarations"].append({"origin":"YAML","text_status":"INVALID_TYPE"})
        try:entry["status"]=h.unit_status(field,item)
        except h.Fail as e:entry["status"]=str(e)
        results.append(entry)
    return results

def capture(raw,etag_sha,out):
    h.need(bool(re.fullmatch(r"[a-f0-9]{64}",etag_sha)),"ETAG_COMMITMENT")
    schema,footer=metadata_only(raw)
    out.mkdir(mode=0o700,parents=False,exist_ok=False)
    # Original bytes must survive rejection of scientific/schema gate.
    atomic(out/"_common_metadata",raw)
    receipt={"object_sha256":h.sha(raw),"etag_sha256":etag_sha,"bytes":len(raw),
        "footer_bytes":footer,"column_count":len(schema.names),"source_rows":0,"source_row_groups":0,
        "official_object":"https://"+h.HOST+h.PATH,"source_query_permitted":False}
    atomic(out/"CUSTODY.json",(json.dumps(receipt,sort_keys=True)+"\n").encode())
    try:
        result=h.schema_proof(raw);strict={"status":"PASS","result":result}
    except h.Fail as e:strict={"status":str(e)}
    except Exception:strict={"status":"RUNTIME_FAILURE"}
    try:detail={"status":"COMPLETE","fields":diagnostic(schema)}
    except h.Fail as e:detail={"status":str(e)}
    except Exception:detail={"status":"RUNTIME_FAILURE"}
    report={"original_strict_gate":strict,"diagnostic":detail,"source_query_permitted":False}
    atomic(out/"DIAGNOSTIC.json",(json.dumps(report,sort_keys=True)+"\n").encode())
    manifest="".join(h.sha((out/name).read_bytes())+"  "+name+"\n" for name in ("_common_metadata","CUSTODY.json","DIAGNOSTIC.json"))
    atomic(out/"SHA256SUMS.txt",manifest.encode("ascii"))
    return report

def main():
    try:
        raw,etag_sha=h.fetch_once()
        report=capture(raw,etag_sha,pathlib.Path(sys.argv[1]))
        print(json.dumps({"outcome":"FORENSIC_CUSTODY_COMPLETE","strict_status":report["original_strict_gate"]["status"],
            "diagnostic_status":report["diagnostic"]["status"],"official_requests":1,"source_rows":0,"source_query_permitted":False},sort_keys=True))
    except h.Fail as e:
        print(json.dumps({"outcome":str(e),"official_requests_at_most":1,"source_query_permitted":False},sort_keys=True))
        raise SystemExit(1)
    except Exception:
        print("FORENSIC_RUNTIME_FAILURE");raise SystemExit(1)
    if report["diagnostic"]["status"]!="COMPLETE" or report["original_strict_gate"]["status"]!="PASS":raise SystemExit(1)

if __name__=="__main__":main()
