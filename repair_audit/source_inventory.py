"""Reproducible review index. A lexical match is a lead, not a finding."""
from pathlib import Path
import re, json, hashlib, sys
root=Path(__file__).resolve().parents[1]
src=root/'app/src/main/java/com/synthesis'
patterns={
    "catalog_or_model":r'getCurated|SYNTHETIC|[Bb]enchmark|[Cc]urated|[Ss]imulated|[Ss]napshot|[Pp]reset',
    "literal_target":r'"[^"\n]*(?:TOI-\d|WASP-\d|TIC \d|TRAPPIST-|Kepler-\d|K2-\d)',
    "numeric_series":r'(?:DataPoint|ObservedTransit|TelemetryPoint)\(\s*[-+]?\d|(?:val|var) \w+ = listOf\(\s*[-+]?\d',
    "fixed_collection":r'\blistOf\(',
    "external_io":r'@GET\(|@POST\(|https://|\.execute\(|\.query\w+\(',
    "significance":r'\bFAP\b|[Ff]alseAlarm|confidenceSigma|[Ss]ignificance',
}
rows=[]
for p in sorted(src.rglob('*.kt')):
    s=p.read_text()
    matches={k:[i for i,line in enumerate(s.splitlines(),1) if re.search(pat,line)] for k,pat in patterns.items()}
    rows.append(dict(file=p.relative_to(src).as_posix(),sha256=hashlib.sha256(p.read_bytes()).hexdigest(),
                     functions=re.findall(r'(?m)^\s*(?:(?:private|internal|public|override|suspend|inline)\s+)*fun\s+([\w.]+)',s),
                     review_lines={k:v for k,v in matches.items() if v}))
def code(name):
    return next(src.rglob(name+'.kt')).read_text()
hunt=code('DeepHuntViewModel')
assert hunt.count('repository.getTopAtmosphericTsmScores()')==1
assert 'candidate.enteredManually' in hunt
assert hunt.count('_atmosphericScores.value = emptyList()')>=4
assert 'TRANZITE DETECTATE' not in code('DeepHuntScreen')
assert 'Prioritizează stele virgine / Non-TOI' not in code('DeepHuntScreen')
assert 'candidate.isLocalSnapshot' in code('ExoplanetScreen')
assert 'sourceCount = observedInputs.size' in code('AdvancedDiscoveryViewModel')
assert 'CALIBRATED_BLS_FAP   : UNAVAILABLE' in code('AgencyReportProtocolService')
assert 'Individual FAP: UNAVAILABLE' in code('RealVettingPdfExporter')
assert '"individual_fap", "UNAVAILABLE"' in code('RealVettingPdfExporter')
print(json.dumps(rows,ensure_ascii=False,indent=2))
