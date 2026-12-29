"""Target-free MAST Gaia DR3 HATS metadata proof. No source-row API."""
import hashlib, http.client, io, json, re, ssl, struct, time
import pyarrow as pa
import pyarrow.parquet as pq
import yaml
from yaml.events import AliasEvent

HOST = "stpubdata.s3.amazonaws.com"
PATH = "/gaia/gaia_dr3/public/hats/gaia/dataset/_common_metadata"
CAP = 4*1024*1024
CORRS = ("ra_dec_corr","ra_parallax_corr","ra_pmra_corr","ra_pmdec_corr","dec_parallax_corr",
         "dec_pmra_corr","dec_pmdec_corr","parallax_pmra_corr","parallax_pmdec_corr","pmra_pmdec_corr")
SOURCE = ("source_id","solution_id","designation","ref_epoch","ra","ra_error","dec","dec_error",
          "parallax","parallax_error","pmra","pmra_error","pmdec","pmdec_error",*CORRS,
          "astrometric_params_solved","radial_velocity","radial_velocity_error","ruwe",
          "duplicated_source","non_single_star","phot_g_mean_mag")
EXTRA = ("phot_g_mean_flux","phot_g_mean_flux_error")
FIELDS = SOURCE + EXTRA
assert len(SOURCE)==31 and len(set(FIELDS))==33
DOUBLE = {"ref_epoch","ra","dec","parallax","pmra","pmdec","phot_g_mean_flux"}
FLOAT = set(FIELDS)-DOUBLE-{"source_id","solution_id","designation","astrometric_params_solved","non_single_star","duplicated_source"}
DIM = {"","1"}
PM = {"mas/yr","mas/a","mas.yr**-1","mas.a**-1","mas yr-1","mas yr**-1","mas yr^-1","mas.yr-1","mas / yr","mas / a"}
RV = {"km/s","km.s**-1","km s-1","km s**-1","km s^-1","km.s-1","km / s"}
FLUX = {"electron / s","electron/s","electron s-1","electron s**-1","e-/s","electron s^-1"}

class Fail(Exception):
    pass

def need(ok, category):
    if not ok:
        raise Fail(category)

def sha(b):
    return hashlib.sha256(b).hexdigest()

def expected_type(name):
    if name in DOUBLE: return pa.float64()
    if name in FLOAT: return pa.float32()
    if name in ("source_id","solution_id"): return pa.int64()
    if name=="designation": return pa.string()
    if name=="astrometric_params_solved": return pa.int8()
    if name=="non_single_star": return pa.int16()
    if name=="duplicated_source": return pa.bool_()
    raise Fail("LOCAL_CONTRACT")

def units(name):
    if name in ("ra","dec"): return {"deg"}
    if name=="ref_epoch": return {"yr","a"}
    if name in ("pmra","pmdec","pmra_error","pmdec_error"): return PM
    if name in ("parallax","ra_error","dec_error","parallax_error"): return {"mas"}
    if name in ("radial_velocity","radial_velocity_error"): return RV
    if name=="phot_g_mean_mag": return {"mag"}
    if name in EXTRA: return FLUX
    return DIM

class UniqueSafe(yaml.SafeLoader):
    def construct_mapping(self,node,deep=False):
        result={}
        for k,v in node.value:
            key=self.construct_object(k,deep=deep)
            need(type(key) is str and key not in result,"YAML_DUPLICATE_OR_KEY")
            result[key]=self.construct_object(v,deep=deep)
        return result

def yaml_declarations(raw):
    if raw is None: return {}
    need(len(raw)<=512*1024,"YAML_SIZE")
    try:
        # Never instantiate YAML aliases or arbitrary tags.
        n=0
        for event in yaml.parse(raw):
            n+=1
            need(n<=25000 and not isinstance(event,AliasEvent),"YAML_ALIAS_OR_SIZE")
        data=yaml.load(raw,Loader=UniqueSafe)
    except Fail: raise
    except (yaml.YAMLError,UnicodeError,TypeError,ValueError,RecursionError): raise Fail("YAML_INVALID")
    need(type(data) is dict and type(data.get("datatype")) is list,"YAML_DECLARATIONS")
    found={}
    for item in data["datatype"]:
        need(type(item) is dict and type(item.get("name")) is str and item["name"] not in found,"YAML_DECLARATIONS")
        found[item["name"]]=item
    return found

def unit_status(field,item):
    # Missing is not a verified unit. Unit conflict is not silently overridden.
    declarations=[]
    for key in (b"unit",b"units"):
        if field.metadata is not None and key in field.metadata:
            try: declarations.append(field.metadata[key].decode("utf-8"))
            except UnicodeError: raise Fail("UNIT_ENCODING")
    if item is not None and "unit" in item:
        v=item["unit"]
        need(isinstance(v,str) or v is None,"UNIT_DECLARATION")
        if v is not None: declarations.append(v)
    need(all(x.strip() in units(field.name) for x in declarations),"UNIT_CONFLICT")
    return "DECLARED" if declarations else "ABSENT"

def schema_proof(raw):
    need(12<=len(raw)<=CAP and raw[:4]==b"PAR1" and raw[-4:]==b"PAR1","PARQUET_MAGIC")
    footer=struct.unpack("<I",raw[-8:-4])[0]
    # Metadata-only object: header + footer payload + length and magic. No row bytes or prefix.
    need(footer>0 and footer==len(raw)-12,"PARQUET_FOOTER_EXTENT")
    try:
        p=pq.ParquetFile(pa.BufferReader(raw),pre_buffer=False,buffer_size=0,
                         thrift_string_size_limit=CAP,thrift_container_size_limit=25000,
                         page_checksum_verification=True,arrow_extensions_enabled=False)
        schema=p.schema_arrow; metadata=p.metadata
    except (ValueError,TypeError,OverflowError,pa.ArrowException): raise Fail("PARQUET_PARSE")
    need(metadata.num_rows==0 and metadata.num_row_groups==0,"NOT_METADATA_ONLY")
    need(len(schema.names)==len(set(schema.names)),"SCHEMA_DUPLICATE")
    need(len(schema.names)==153 and "_healpix_29" in schema.names and schema.field("_healpix_29").type==pa.int64(),"SCHEMA_COLUMN_COUNT")
    found=yaml_declarations((schema.metadata or {}).get(b"table_meta_yaml"))
    type_ok=0; unit_declared=0; physical_declared=0; physical_required=0; extras=0
    for name in FIELDS:
        need(name in schema.names,"FIELD_MISSING")
        field=schema.field(name)
        need(field.type==expected_type(name),"FIELD_TYPE")
        type_ok+=int(name in SOURCE)
        extras+=int(name in EXTRA)
        status=unit_status(field,found.get(name))
        unit_declared+=int(status=="DECLARED")
        physical_required+=int(units(name)!=DIM)
        physical_declared+=int(status=="DECLARED" and units(name)!=DIM)
    return dict(schema_sha256=sha(raw),bytes=len(raw),columns=len(schema.names),footer_bytes=footer,
                source_rows=0,source_row_groups=0,dr3_required_verified=type_ok,dr3_required_total=len(SOURCE),
                extra_flux_fields_verified=extras,other_legacy_tables_not_in_product=10,
                embedded_unit_declared_fields=unit_declared,embedded_unit_total=len(FIELDS),
                physical_units_declared=physical_declared,physical_units_required=physical_required,
                all_physical_units_embedded=physical_declared==physical_required,
                source_id_signed_int64=True,correlation_float32_fields=10,
                legacy_dr2_bridge_verified_here=False,
                source_query_permitted=False)

def fetch_once():
    # HTTPConnection does not follow redirects or automatically retry failed requests.
    c=http.client.HTTPSConnection(HOST,443,timeout=60,context=ssl.create_default_context())
    try:
        c.request("GET",PATH,headers={"Accept-Encoding":"identity","User-Agent":"SINTESYS-static-schema-proof/1"})
        r=c.getresponse()
        need(r.status==200,"HTTP_STATUS")
        hs={}
        for k,v in r.getheaders():
            k=k.lower()
            if k in ("content-length","etag","content-encoding","transfer-encoding"):
                need(k not in hs,"HTTP_DUPLICATE_HEADER");hs[k]=v
        need("transfer-encoding" not in hs and hs.get("content-encoding","identity")=="identity","HTTP_ENCODING")
        length=hs.get("content-length","")
        need(bool(re.fullmatch(r"[0-9]+",length)) and len(length)<=8,"HTTP_LENGTH")
        length=int(length);need(12<=length<=CAP,"HTTP_BUDGET")
        etag=hs.get("etag","")
        need(bool(re.fullmatch(r'"[0-9a-fA-F]{32}(?:-[1-9][0-9]*)?"',etag)),"HTTP_ETAG")
        raw=r.read(length)
        need(len(raw)==length,"HTTP_TRUNCATED")
        # HTTPResponse enforces exact Content-Length framing; no extra body request.
        return raw,sha(etag.encode("ascii"))
    finally:
        c.close()

def main():
    before=time.monotonic()
    try:
        raw,etagsha=fetch_once()
        data=schema_proof(raw)
        data.update(outcome="DR3_STATIC_SCHEMA_ONLY",official_requests=1,etag_sha256=etagsha,
                    wall_ms=int((time.monotonic()-before)*1000),target_queries=0)
        print(json.dumps(data,sort_keys=True))
    except Fail as e:
        print(json.dumps({"outcome":str(e),"official_requests_at_most":1,"target_queries":0},sort_keys=True))
        raise SystemExit(1)
    except Exception:
        print(json.dumps({"outcome":"TRANSPORT_OR_RUNTIME_FAILURE","official_requests_at_most":1,"target_queries":0},sort_keys=True))
        raise SystemExit(1)

if __name__=="__main__":
    main()
