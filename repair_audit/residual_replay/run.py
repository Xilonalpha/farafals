"""Run from repository root with Python 3.10+, Kotlin CLI and a Java runtime.
Use an existing directory of the pinned FITS products or supply --download.
"""
from pathlib import Path
import argparse, hashlib, json, re, subprocess
from tempfile import TemporaryDirectory

base = Path(__file__).resolve().parent
archive = base.parent / 'rc123_observed'
products = [json.loads(row) for f in ('results.jsonl','holdout/observed.jsonl')
            for row in (archive/f).read_text().splitlines() if row]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("directory", type=Path)
parser.add_argument("--download", action="store_true")
parser.add_argument("--fap-trace", action="store_true")
group = parser.add_mutually_exclusive_group()
group.add_argument("--control-trace", action="store_true")
group.add_argument("--trace-manifest", type=Path,
                   help="SHA-pinned exploratory products; requires --fap-trace")
args = parser.parse_args()
directory = args.directory.resolve()
directory.mkdir(parents=True,exist_ok=True)
if args.control_trace or args.trace_manifest:
    if not args.fap_trace:
        parser.error("Custom cohorts require --fap-trace")
    if args.control_trace:
        products = [r for r in json.loads((directory/'controls.json').read_text())
                    if r['status']=='UNREVIEWED_CANDIDATE']
        if len({r['tic_id'] for r in products}) != len(products):
            raise ValueError('Duplicate target identities')
    else:
        products = json.loads(args.trace_manifest.read_text())
    if not products:
        raise ValueError('Empty product manifest')
paths = []
for r in products:
    if not re.fullmatch(r"tess[0-9]{13}-s[0-9]{4}-[0-9]{16}-[0-9]{4}-s_lc\.fits",r['file']):
        raise ValueError('Invalid MAST SPOC product name')
    if not re.fullmatch(r"[0-9a-f]{64}",r['sha256']):
        raise ValueError('Missing SHA-256 pin')
    path = directory/r['file']
    if not path.exists() and args.download:
        url = 'https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+path.name
        subprocess.run(['curl','-fsSL','--retry','4','--max-time','180',url,'-o',str(path)],check=True)
    if hashlib.sha256(path.read_bytes()).hexdigest() != r['sha256']:
        raise ValueError(path)
    paths.append(str(path))
if len(set(paths)) != (len(products) if args.control_trace or args.trace_manifest else 179):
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
    for name in (('FapTrace',) if args.fap_trace else ('Replay','Control','Paired')):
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
