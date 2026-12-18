"""Network control only. Never assign a peak to the entire host system."""
import json, subprocess, datetime, urllib.parse
q="select pl_name,pl_orbper from pscomppars where hostname='TOI-700'"
url="https://exoplanetarchive.ipac.caltech.edu/TAP/sync?"+urllib.parse.urlencode(dict(query=q,format="json"))
data=json.loads(subprocess.check_output(["curl","-fsSL","--max-time","25",url]))
periods={r['pl_name']:float(r['pl_orbper']) for r in data}
assert len(periods)==len(data) and all(0<p<1e6 for p in periods.values())
assert abs(periods["TOI-700 d"]-37.423457)<.01
peak=16.060689594108553
matches=[k for k,p in periods.items() if abs(peak/p-1)<=.01]
assert matches==["TOI-700 c"], periods
print(json.dumps(dict(url=url,utc=datetime.datetime.now(datetime.timezone.utc).isoformat(),periods_days=periods,sector3_peak_days=peak,match_within_one_percent=matches),indent=2))
