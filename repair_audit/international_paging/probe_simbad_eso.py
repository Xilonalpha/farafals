#!/usr/bin/env python3
"""Read-only official TAP liveness controls. Metadata is never a data receipt."""
import urllib.parse as u, subprocess as s, concurrent.futures as c
from pathlib import Path
import hashlib
import argparse
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("out", type=Path, help="Local output directory for exact probes")
args=parser.parse_args()
root=args.out
root.mkdir(parents=True,exist_ok=True)
simhosts=['simbad.cfa.harvard.edu','simbad.idia.ac.za','simbad.cds.unistra.fr','simbad.unistra.fr']
base=[('sim-tiny-'+h,'https://'+h+'/simbad/sim-tap/sync',"SELECT TOP 2 oid,main_id,otype,ra,dec FROM basic WHERE main_id='TOI-700' ORDER BY oid ASC",'GET') for h in simhosts]
base += [('eso-meta','https://archive.eso.org/tap_obs/sync',"SELECT TOP 2 column_name FROM TAP_SCHEMA.columns WHERE table_name='ivoa.ObsCore' AND column_name='obs_publisher_did'",'GET'),
('eso-point','https://archive.eso.org/tap_obs/sync',"SELECT TOP 2 obs_publisher_did,obs_id,target_name,s_ra,s_dec FROM ivoa.ObsCore WHERE target_name='TOI-700' ORDER BY obs_publisher_did ASC",'GET'),
('eso-cone-get','https://archive.eso.org/tap_obs/sync',"SELECT TOP 5 obs_publisher_did,obs_id,target_name,s_ra,s_dec FROM ivoa.ObsCore WHERE s_dec BETWEEN -65.59597821485977 AND -65.56264488152643 AND s_ra BETWEEN 97.056435 AND 97.137138 AND 1=CONTAINS(POINT('ICRS',s_ra,s_dec),CIRCLE('ICRS',97.0967865903209,-65.5793115481931,0.016666666666666666)) AND obs_publisher_did IS NOT NULL ORDER BY obs_publisher_did ASC",'GET'),
('eso-post-count','https://archive.eso.org/tap_obs/sync',"SELECT TOP 1 obs_id FROM ivoa.ObsCore",'POST')]
for key,url in (
    ("eso-vosi-availability","https://archive.eso.org/tap_obs/availability"),
    ("eso-vosi-schema","https://archive.eso.org/tap_obs/tables"),
    ("eso-vosi-capabilities","https://archive.eso.org/tap_obs/capabilities"),
    ("harvard-vosi-availability","https://simbad.cfa.harvard.edu/simbad/sim-tap/availability"),
):
    base.append((key,url,"","VOSI"))
def call(x):
 tag,url,q,method=x
 data=u.urlencode({'REQUEST':'doQuery','LANG':'ADQL','FORMAT':'csv','QUERY':q})
 target=root/(tag+'.txt')
 args=['curl','-sSL','--connect-timeout','35','--max-time','80','-o',str(target),'-w','HTTP=%{http_code} time=%{time_total} effective=%{url_effective}', '--user-agent','SINTESYS/1.0 (Android astronomy; https://github.com/Xilonalpha/farafals)']
 r=s.run(args+([url] if method=='VOSI' else [url+'?'+data] if method=='GET' else ['--data',data,url]),text=True,capture_output=True)
 body=target.read_bytes() if target.exists() else b''
 print(tag, r.returncode,r.stdout.strip(),r.stderr.strip(),len(body),hashlib.sha256(body).hexdigest(),repr(body[:150]),flush=True)
 (root/(tag+'.json')).write_text(__import__('json').dumps({'name':tag,'endpoint':url,'query':q,'method':method,'curlExit':r.returncode,'transfer':r.stdout,'diagnostic':r.stderr,'bytes':len(body),'sha256':hashlib.sha256(body).hexdigest()}))
with c.ThreadPoolExecutor() as ex:list(ex.map(call,base))
