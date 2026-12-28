"""Replay both raw TPFs inside WorkManager. Exercise a crash in the residual pass."""
from pathlib import Path
import json,sys,hashlib,subprocess
here=Path(__file__).resolve().parent
base=Path(sys.argv[1])
subprocess.run([sys.executable,str(here/'catalog.py'),str(base)],check=True)
inputs=json.loads((base/'catalog-data.json').read_text())
products={}
for l in (here/'PIXEL.txt').read_text().splitlines():
    if l.endswith('s_tp.fits'):
        sha,name=l.split()
        assert name==Path(name).name and hashlib.sha256((base/'tpf'/name).read_bytes()).hexdigest()==sha
        products[name]=sha
assert len(products)==2
inputs['pixels']=products
data=base/'integrated-data.json'
data.write_text(json.dumps(inputs,separators=(',',':'),allow_nan=False))
pin=hashlib.sha256(data.read_bytes()).hexdigest()
original=hashlib.sha256((base/'catalog-data.json').read_bytes()).hexdigest()
s=(base/'catalog/Restart.kt').read_text()
assert s.count(original)==2
s=s.replace(original,pin)
def change(old,new):
    global s
    assert s.count(old)==1,old
    s=s.replace(old,new)
change('pair.tic==388104525L && mode=="continuous"','pair.tic==388104525L')
change('val apiCalls=mutableSetOf<String>()','''val apiCalls=mutableSetOf<String>()
        val pixels=inputs.getJSONObject("pixels")
        val tpHits=mutableSetOf<String>()
        val tpFolder=File(checkNotNull(System.getProperty("pair.tp")))
        val pixelFiles=selected.associate { row ->
            val tpf=File(row[3]).name.replace("_lc.fits","_tp.fits")
            val url="https://mast.stsci.edu/api/v0.1/Download/file?uri="+
                java.net.URLEncoder.encode("mast:TESS/product/"+tpf,"UTF-8")
            url to tpf
        }''')
change('dv.has(uri)->','''uri in pixelFiles->{
                    val name=pixelFiles.getValue(uri)
                    check(tpHits.add(name))
                    File(tpFolder,name).readBytes().also{check(hash(it)==pixels.getString(name))}
                }
                dv.has(uri)->''')
change('if(mode=="stop" && folder.listFiles()', 'if(mode=="stop" && sealed().size>=4 && folder.listFiles()')
change('check(marker.createNewFile())','''check(tpHits.size==2 && apiCalls.size==4 && usedDv.size==39)
                            check(marker.createNewFile())''')
change('check(apiCalls.size==4 && usedDv.size==39)','''println("TPF_REQUESTS="+tpHits.size+" CATALOGUE_REQUESTS="+(apiCalls.size+usedDv.size))
                check(apiCalls.size==4 && usedDv.size==39)
                check(if (mode=="resume") tpHits.isEmpty() else tpHits.size==2)
                val vetting=result.getJSONArray("results").getJSONObject(0).getJSONObject("pixelAndExternalVetting")
                val screens=vetting.getJSONArray("pixels")
                check(screens.length()==2)
                repeat(2){i->
                    val row=screens.getJSONObject(i)
                    check(row.getString("status")=="NEAR_TARGET")
                    check(row.getString("targetPixelSha256")==pixels.getString(row.getString("targetPixelUri").substringAfterLast('/')))
                }''')
folder=base/'integrated'
folder.mkdir(exist_ok=True)
(folder/'Restart.kt').write_text(s)
sh=(base/'catalog.sh').read_text().replace('b="$out/catalog"','b="$out/integrated"')
sh=sh.replace('"-Dpair.catalog=$out/catalog-data.json"','"-Dpair.catalog=$out/integrated-data.json" "-Dpair.tp=$out/tpf"')
sh=sh.replace('if [[ "$3" == 388104525 ]]; then modes=(continuous);fi','test "$3" == 388104525')
(base/'integrated.sh').write_text(sh)
