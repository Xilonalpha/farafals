"""Cross-check replay files, never tune a threshold using these outcomes."""
from pathlib import Path
import csv
import sys
from collections import Counter

root = Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).parent

def trials(name):
    with (root / (name+"-results.tsv")).open() as stream:
        return [r for r in csv.DictReader(stream, delimiter="\t") if r["scopeType"]=="TRIAL"]

rows = trials("ultra")
assert len(rows)==6
# External values for retrospective comparison only. Never input to the grid.
for tic, reference in [("34068865",.3219226),("372207328",.2792210)]:
    group = {r["arm"]:r for r in rows if r["tic"]==tic}
    assert set(group)=={"DOMINANT","SHORT_BAND_REVIEW","ULTRA_REVIEW_ONLY"}
    for arm,r in group.items():
        delta = abs(float(r["periodDays"])-reference)*86400
        print(tic,arm,"absolute period difference (s)",round(delta,4),r["holdoutStatus"])
        assert r["B_repeatGate"]=="false"
rows = trials("adaptive")
extra = []
for tic in ("259377017","307210830","309658221","388857263"):
    def arm(name):
        return [r for r in rows if r["tic"]==tic and r["arm"]==name]
    before, after = arm("BEFORE"),arm("AFTER")
    assert len(before)==3 and len(after)>=3
    assert [dict(r,arm="AFTER") for r in before]==after[:3]
    assert len({r["periodDays"] for r in after})==len(after)
    extra.extend(after[3:])
assert len(extra)==111
assert all(r["B_repeatGate"]=="false" for r in extra)
print("Additional fixed predictions",Counter(r["holdoutStatus"] for r in extra))
