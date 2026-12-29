"""Load complete preselected NASA TAP and Exo.MAST public records into the real catalogue code."""
import hashlib,sys,json,subprocess
from pathlib import Path
from urllib.parse import urlparse,parse_qs
here=Path(__file__).resolve().parent
if not __debug__:raise RuntimeError('Assertions required')
base=Path(sys.argv[1])
a,b=[json.loads((base/f'archive{i}.json').read_text()) for i in [1,2]]
assert a['tces']['sha256']==b['tces']['sha256']=='80beaaf3eda072a2550fd2544b439d5feb4f4d27dd5b78e708ed1602c63a7baa'
listing=json.loads(a['tces']['value'])['TCE']
assert len(listing)==len(set(listing))==38
queries={}
for k in ('toi','ps','toi_count','ps_count'):
    uri=a[k]['uri']
    q=parse_qs(urlparse(uri).query)['query'][0]
    assert urlparse(uri).hostname=='exoplanetarchive.ipac.caltech.edu' and '388104525' in q
    queries[q]=a[k]['value']
    if k.endswith('_count'):assert queries[q]==[dict(rows_count=len(a[k[:-6]]['value']))]
assert len(queries)==4
assert a['toi']['value'][0]['tid']==388104525 and a['ps']['value'][0]['tic_id']=='TIC 388104525'
dvs={}
for j in range(-1,len(listing)):
    x=(a if j<24 else b)['tces' if j<0 else 'dv'+str(j)]
    assert hashlib.sha256(x['value'].encode()).hexdigest()==x['sha256']
    assert x['uri'].startswith('https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/388104525/')
    if j>=0:
        h=json.loads(x['value'])['DV Data Header']
        assert int(h['TICID'])==388104525 and h['SECTORS']+':'+h['EXTNAME']==listing[j]
    dvs[x['uri']]=x['value']
assert len(dvs)==39
bound=base/'catalog-data.json'
bound.write_text(json.dumps(dict(dv=dvs,tap=queries),separators=(',',':'),allow_nan=False))
pin=hashlib.sha256(bound.read_bytes()).hexdigest()
original=here/'restart.py'
assert hashlib.sha256(original.read_bytes()).hexdigest()=='28bd3a8d7371ef116794d511426141d0519dfc9a83fe2b89d793f94dd628f8a1'
kt=base/'catalog'/'Restart.kt'
kt.parent.mkdir(exist_ok=True)
subprocess.run([sys.executable,str(original),str(kt)],check=True)
s=kt.read_text().replace('import android.app.Application','''import android.app.Application
import com.google.gson.Gson
import com.synthesis.data.remote.dto.*''')
def sub(old,new):
    global s
    assert s.count(old)==1,old
    s=s.replace(old,new)
sub('val calls=java.util.Collections','''check(pair.tic==388104525L && mode=="continuous")
        val snapshot=File(checkNotNull(System.getProperty("pair.catalog"))).readBytes()
        check(hash(snapshot)=="'''+pin+'''")
        val inputs=JSONObject(snapshot.toString(Charsets.UTF_8))
        val dv=inputs.getJSONObject("dv")
        val query=inputs.getJSONObject("tap")
        val apiCalls=mutableSetOf<String>()
        val usedDv=mutableSetOf<String>()
        val nasa=Proxy.newProxyInstance(ExoplanetArchiveApi::class.java.classLoader,
            arrayOf(ExoplanetArchiveApi::class.java)){_,method,args ->
            val key=args[0] as String
            check(args[1]=="json" && apiCalls.add(key))
            val source=query.getJSONArray(key).toString()
            when(method.name){
                "queryToiTable"->Gson().fromJson(source,Array<TessObjectOfInterestDto>::class.java).toList()
                "queryToiSurveyCount"->Gson().fromJson(source,Array<ToiSurveyCountDto>::class.java).toList()
                "queryConfirmedTable"->Gson().fromJson(source,Array<ConfirmedExoplanetDto>::class.java).toList()
                else->error("unexpected query")
            }
        } as ExoplanetArchiveApi
        val calls=java.util.Collections''')
sub('offline(ExoplanetArchiveApi::class.java)','nasa')
sub('val bytes=sources[request.url.toString()] ?: error("No archived service for "+request.url.host)\\n            calls.add(hash(bytes))'.replace('\\n','\n'),'''val uri=request.url.toString()
            val bytes=when {
                uri in sources->sources.getValue(uri).also { calls.add(hash(it)) }
                dv.has(uri)->dv.getString(uri).toByteArray().also{check(usedDv.add(uri))}
                else->throw IOException("Unarchived product for "+request.url.host)
            }''')
sub('check(result.getString("status")==if(pair.tic==388104525L)"UNRESOLVED_NASA_TOI" else "A_BELOW_THRESHOLD")','''check(apiCalls.size==4 && usedDv.size==39)
                check(result.getString("status") !in setOf("YIELDED","UNRESOLVED_NASA_TOI"))
                check(result.isNull("fap") && !result.getBoolean("promotion"))
                println("ARCHIVED_TAP="+apiCalls.size+" EXOMAST="+usedDv.size)''')
sub('val plan=hash((selected','val plan=hash(("'+pin+'"+selected')
kt.write_text(s)
sh=(here/'restart.sh').read_text()
sh=sh.replace('b="$out/restart"','b="$out/catalog"').replace('python3 "$L/restart.py" "$b/Restart.kt"','test -s "$b/Restart.kt"').replace('"-Dpair.mode=$mode"','"-Dpair.catalog=$out/catalog-data.json" "-Dpair.mode=$mode"')
(base/'catalog.sh').write_text(sh)
