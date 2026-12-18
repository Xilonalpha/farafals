"""Run from repository root with Python 3.10+, Kotlin CLI and a Java runtime.
Use an existing directory of the pinned FITS products or supply --download.
"""
from pathlib import Path
import hashlib, json, subprocess, sys
from tempfile import TemporaryDirectory

base = Path(__file__).resolve().parent
archive = base.parent / 'rc123_observed'
products = [json.loads(row) for f in ('results.jsonl','holdout/observed.jsonl')
            for row in (archive/f).read_text().splitlines() if row]
directory = Path(sys.argv[1]).resolve()
directory.mkdir(parents=True,exist_ok=True)
control_mode = '--control-trace' in sys.argv
if control_mode:
    if '--fap-trace' not in sys.argv:
        raise ValueError('Control mode requires FAP trace')
    products = [r for r in json.loads((directory/'controls.json').read_text())
                if r['status']=='UNREVIEWED_CANDIDATE']
    if not products or len({r['tic_id'] for r in products}) != len(products):
        raise ValueError('Missing or duplicate controls')
paths = []
for r in products:
    path = directory/r['file']
    if not path.exists() and '--download' in sys.argv:
        url = 'https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+path.name
        subprocess.run(['curl','-fsSL','--retry','4','--max-time','180',url,'-o',str(path)],check=True)
    if hashlib.sha256(path.read_bytes()).hexdigest() != r['sha256']:
        raise ValueError(path)
    paths.append(str(path))
if len(set(paths)) != (len(products) if control_mode else 179):
    raise ValueError('Unexpected distinct product count')

source = Path('app/src/main/java/com/synthesis/engine/xilon/TessFitsLightCurveEngine.kt').read_text()
def part(start,end):
    i = source.index(start)
    return source[i:source.index(end,i)]

# Verbatim production methods. Replace the Android container and unused plot DTO only.
engine = """package com.synthesis.engine.xilon
import java.nio.*
import kotlin.math.*
""" + part('data class RawFitsCadence','data class RealFitsBlsResult') + """
data class MastPhotometryPoint(val phase:Double,val detrendedFlux:Double,val modelFlux:Double?)
class Engine {
""" + part('    private data class FitsColumnDef','    private data class MastProductRef') + '\n' + part(
    '    internal data class ParsedFitsTable','\n}\n\ninternal fun supportedEpochs') + '\n}\n' + part(
    'internal fun supportedEpochs','data class SectorCheck') + '\n'
with TemporaryDirectory() as tmp:
    for name in (('FapTrace',) if '--fap-trace' in sys.argv else ('Replay','Control','Paired')):
        src = Path(tmp)/(name+'.kt')
        # Both entry points share exactly the same engine.
        src.write_text(engine+(base/(name+'.kt.in')).read_text())
        jar = Path(tmp)/(name+'.jar')
        subprocess.run(['kotlinc',str(src),'-include-runtime','-d',str(jar)],check=True)
        result = subprocess.run(['java','-Xmx1g','-jar',str(jar)],input='\n'.join(paths)+'\n',
                                text=True,stdout=subprocess.PIPE,check=True)
        lines = sorted(result.stdout.splitlines())
        if name == 'FapTrace':
            from collections import defaultdict
            import math
            groups = defaultdict(list)
            for line in lines:
                file, trial, status, sde, residue, significant = line.split('\t')
                groups[file].append(int(trial))
                for value in (sde, residue):
                    if value != 'NA' and not math.isfinite(float(value)):
                        raise ValueError('Nonfinite statistic')
            if set(groups) != {Path(p).name for p in paths}:
                raise ValueError('Incomplete trace')
            if any(sorted(v) != list(range(1,len(v)+1)) or len(v)>3 for v in groups.values()):
                raise ValueError('Invalid trial sequence')
            (directory/'faptrace.tsv').write_text('\n'.join(lines)+'\n')
            print('Observed trace:',len(groups),'products',len(lines),'trials; not calibrated FAP')
            continue
        if len(lines) != len(paths)*({'Replay':1,'Control':3,'Paired':2}[name]):
            raise ValueError('Incomplete run')
        out = directory/(name.lower()+'.tsv')
        out.write_text('\n'.join(lines)+'\n')
        expected = (base/out.name).read_text().splitlines()
        if lines != expected:
            raise ValueError(f'Inspect {out} for differences including JVM rounding')
        print(name,len(lines),'rows matched')
