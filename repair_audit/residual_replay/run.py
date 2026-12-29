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
group.add_argument("--preregistered-plan", type=Path,
                   help="Replay a frozen cohort; requires --plan-sha256 and --fap-trace")
parser.add_argument("--plan-sha256")
args = parser.parse_args()
if bool(args.preregistered_plan) != bool(args.plan_sha256):
    parser.error("--preregistered-plan and --plan-sha256 must be supplied together")
directory = args.directory.resolve()
directory.mkdir(parents=True,exist_ok=True)
cohort_mode = args.control_trace or args.trace_manifest or args.preregistered_plan
plan = None
if cohort_mode:
    if not args.fap_trace:
        parser.error("Custom cohorts require --fap-trace")
    if args.control_trace:
        products = [r for r in json.loads((directory/'controls.json').read_text())
                    if r['status']=='UNREVIEWED_CANDIDATE']
        if len({r['tic_id'] for r in products}) != len(products):
            raise ValueError('Duplicate target identities')
    elif args.trace_manifest:
        products = json.loads(args.trace_manifest.read_text())
    else:
        from fap_cohort_bundle import FIELD_PINS, pinned_json, prior_tics, product_roster, sha
        plan = pinned_json(args.preregistered_plan.read_bytes(), args.plan_sha256)
        roster, _ = product_roster(plan, prior_tics())
        products = [dict(file=name, sha256=digest)
                    for _, items in roster.values() for name, digest in items]
        pins = dict(engine_sha256=sha(Path("app/src/main/java/com/synthesis/engine/xilon/TessFitsLightCurveEngine.kt").read_bytes()),
                    harness_sha256=sha((base/"FapTrace.kt.in").read_bytes()),
                    runner_sha256=sha(Path(__file__).read_bytes()))
        if any(plan[k] != pins[k] for k in FIELD_PINS):
            raise ValueError("Current pipeline is not the frozen pipeline")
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
if len(set(paths)) != (len(products) if cohort_mode else 179):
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
            trace = ('\n'.join(lines)+'\n').encode("ascii")
            if plan is not None:
                from fap_cohort_bundle import SCHEMA, trace_maxima
                trace_maxima(trace, {Path(path).name for path in paths})
                receipt = dict(schema=SCHEMA, plan_sha256=args.plan_sha256, trace_sha256=sha(trace),
                               completed=True, executed_products=len(groups),
                               executed_passes=len(lines), **pins)
                receipt_path = directory/"fap-receipt.json"
                receipt_path.write_text(json.dumps(receipt,sort_keys=True,indent=2)+"\n")
                print("Replay receipt SHA-256:",sha(receipt_path.read_bytes()))
            (directory/'faptrace.tsv').write_bytes(trace)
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
