"""Probe the unmodified production Kotlin search on paired SPOC transformations."""
import argparse
import csv
import hashlib
import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

ENGINE = Path("app/src/main/java/com/synthesis/engine/xilon/TessFitsLightCurveEngine.kt")
MODES = ("observed","inverted","block_120min","block_720min","ar1","injected")

def sha(blob):
    return hashlib.sha256(blob).hexdigest()

def validate(report, roster):
    expected = {(r["split"], str(r["tic_id"]), str(r["sector"]), mode)
                for r in roster["observations"] for mode in MODES}
    actual = {}
    for row in csv.reader(report.splitlines(), delimiter="\t"):
        scope=tuple(row[:4])
        if scope in actual or scope not in expected or (
            (row[4]!="OK" or len(row)!=18) and (row[4]!="FAILED" or len(row)!=6)
        ):
            raise ValueError(f"Unexpected result: {row!r}")
        actual[scope]=row
    if set(actual)!=expected:
        raise ValueError("Incomplete paired report; no control can be replaced post hoc")
    return actual

def engine_slice(s):
    def part(a,b):
        i=s.index(a)
        return s[i:s.index(b,i)]
    # All numerical replay callers must retain the real production resource guard.
    # Older pinned source versions predate this class and keep their original slice.
    guard = part("    internal class FitsMemoryBudgetExceeded", "    private class RosterCoverage") \
        if "    internal class FitsMemoryBudgetExceeded" in s else ""
    if "requireFitsHeap(" in s and not guard:
        raise ValueError("Production FITS heap guard missing from source slice")
    return ("package com.synthesis.engine.xilon\n" + ("import java.io.IOException\n" if guard else "")
            + "import java.nio.*\nimport kotlin.math.*\n"
            + part("data class RawFitsCadence","data class RealFitsBlsResult")
            + "data class MastPhotometryPoint(val phase:Double,val detrendedFlux:Double,val modelFlux:Double?)\nclass Engine {\n"
            + guard
            + part("    private data class FitsColumnDef","    private data class MastProductRef")
            + "\n" + part("    internal data class ParsedFitsTable","\n}\n\ninternal fun supportedEpochs")
            + "\n}\n" + part("internal fun supportedEpochs","data class SectorCheck") + "\n")

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("data",type=Path)
    p.add_argument("--roster-sha256",required=True)
    p.add_argument("--kotlinc",default="kotlinc")
    a=p.parse_args()
    base=Path(__file__).resolve().parent
    data=a.data.resolve()
    raw=(data/"roster.json").read_bytes()
    if sha(raw)!=a.roster_sha256:
        raise ValueError("Frozen cohort digest mismatch")
    roster=json.loads(raw)
    pins={Path(n).name:h for h,n in (ln.split("  ",1) for ln in (data/"products-SHA256SUMS.txt").read_text().splitlines())}
    expected_names={r["file"] for r in roster["observations"]}
    if expected_names!=set(pins):
        raise ValueError("Missing or unexpected real FITS product")
    paths=[]
    for r in roster["observations"]:
        f=data/"fits"/r["file"]
        if sha(f.read_bytes())!=pins[f.name]:
            raise ValueError(f"Wrong FITS digest: {f.name}")
        paths.append(r["split"] + "\t" + str(f))
    evidence=ENGINE.read_bytes()
    template=(base/"FapMethodPilot.kt.in").read_bytes()
    kernel=engine_slice(evidence.decode())
    with TemporaryDirectory() as td:
        src=Path(td)/"FapMethodPilot.kt"
        jar=Path(td)/"pilot.jar"
        src.write_text(kernel+template.decode())
        compiler=subprocess.run([a.kotlinc,"-version"],text=True,capture_output=True,check=True)
        subprocess.run([a.kotlinc,str(src),"-include-runtime","-d",str(jar)],check=True)
        jdk=subprocess.run(["java","-version"],text=True,capture_output=True,check=True)
        log=subprocess.run(["java","-Xmx1200m","-jar",str(jar)],input="\n".join(paths)+"\n",
                           text=True,capture_output=True,check=True)
    table=validate(log.stdout,roster)
    (data/"pilot.tsv").write_text(log.stdout)
    summary={}
    for mode in MODES:
        observed=[r for k,r in table.items() if k[3]==mode and r[4]=="OK"]
        lag=[float(r[11]) for r in observed if r[11]!="NA"]
        tails=[float(r[12]) for r in observed if r[12]!="NA"]
        sdes=[float(r[8]) for r in observed]
        summary[mode]=dict(successful=len(observed), total=len(paths),
            sde_range=[min(sdes),max(sdes)] if sdes else None,
            within_gap_lag1_range=[min(lag),max(lag)] if lag else None,
            robust_3sigma_tail_range=[min(tails),max(tails)] if tails else None,
            primary_gated_significant=sum(r[10]=="SIGNIFICANT_TRANSIT" for r in observed),
            injection_period_match_within_2_percent=sum(r[13]=="true" for r in observed),
            injection_ephemeris_agreement=sum(r[14]=="true" for r in observed),
            injection_half_or_double_period_match=sum(r[15]=="true" for r in observed),
            total_passes=sum(int(r[7]) for r in observed),
            target_max_exceeds_primary=sum(float(r[8])>float(r[16]) for r in observed))
    failures=[r for r in table.values() if r[4]=="FAILED"]
    result=dict(scope="engineering paired probe; no real-null calibration",
                independent_adjudicated_null_targets=0, sketches_not_independent=True, targets=len(paths),
                split_counts={s:sum(r["split"]==s for r in roster["observations"]) for s in ["development","evaluation"]},
                engine_sha256=sha(evidence),runner_sha256=sha(Path(__file__).read_bytes()),
                extracted_methods_sha256=sha(kernel.encode()), template_sha256=sha(template),
                roster_sha256=sha(raw),trace_sha256=sha(log.stdout.encode()),
                compiler=(compiler.stderr or compiler.stdout).strip(),jdk=(jdk.stderr or jdk.stdout).strip(),
                methods=summary,failures=failures,individual_fap="UNAVAILABLE",survey_fap="UNAVAILABLE")
    (data/"pilot-summary.json").write_text(json.dumps(result,indent=2,sort_keys=True)+"\n")
    print(json.dumps(result,indent=2,sort_keys=True))

if __name__=="__main__":
    main()
