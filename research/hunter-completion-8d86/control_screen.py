"""FITS + public follow-up cross-check for the declared development frame only.
Keeps all hosts, including failed cases. Cannot release or access a holdout.
"""
import json,math,re,itertools
from pathlib import Path
import numpy as np
from audit_pairs import here,fits,flatten,H,read,raw
from boundaries import run as arithmetic
if not __debug__:raise RuntimeError('Assertions required')
def product(row):
    obs,block=fits(row)
    buf=raw(Path(row[3]))
    def header(start):
        h={}
        for i in range(start,len(buf),80):
            line=buf[i:i+80].decode('ascii')
            if line[:8].strip()=='END':return h,(i+80+2879)//2880*2880
            if line[8:10]=='= ':h[line[:8].strip()]=line[10:].split('/')[0].strip().strip("'").strip()
        raise ValueError('missing END')
    primary,j=header(0)
    h,k=header(j)
    assert h['TTYPE1']=='TIME' and h['TTYPE3']=='CADENCENO' and [h[f'TFORM{i}'] for i in range(1,4)]==['D','E','J']
    stride,n=int(h['NAXIS1']),int(h['NAXIS2'])
    t=np.ndarray(n,dtype='>f8',buffer=buf,offset=k,strides=(stride,))
    cad=np.ndarray(n,dtype='>i4',buffer=buf,offset=k+12,strides=(stride,))
    valid=np.isin(t,obs[0])
    assert np.array_equal(t[valid],obs[0]) and np.all(np.diff(cad[valid])>0)
    m,u=header(k+(stride*n+2879)//2880*2880)
    assert m['EXTNAME']=='APERTURE' and m['BITPIX']=='32'
    assert all(float(m[x])==1 for x in ('CRPIX1P','CRPIX2P','CDELT1P','CDELT2P'))
    assert float(m.get('BZERO','0'))==0 and float(m.get('BSCALE','1'))==1
    w,d=int(m['NAXIS1']),int(m['NAXIS2'])
    mask=np.frombuffer(buf,dtype='>i4',offset=u,count=w*d).reshape(d,w)
    x,y=int(m['CRVAL1P']),int(m['CRVAL2P'])
    pix=sorted((int(x+i),int(y+j)) for j,i in np.argwhere((mask&2)!=0))
    assert pix
    signal=flatten(obs,None)
    meta=dict(tic=row[0],block=block,sha256=row[2],rows=int(valid.sum()),
              crowd=float(h['CROWDSAP']),fraction=float(h['FLFRCSAP']),exposure_days=float(h['TIMEDEL']),
              tmag=float(primary['TESSMAG']),ra=float(primary['RA_OBJ']),dec=float(primary['DEC_OBJ']),
              pixels=pix,rel_mad=float(np.median(abs(signal[1]-np.median(signal[1])))))
    return meta,cad[valid],signal[1]
def admitted(*,new_external,source,truth,coverage,block,whole,domain):
    # All arguments require independent evidence. Missing, null, strings and
    # non-Boolean values fail. This predicate does not authenticate evidence.
    return all(x is True for x in (new_external,source,truth,coverage,block,whole,domain))
def graph(nodes,edges):
    cells={a:{a} for a in nodes}
    for a,b in edges:
        for t in (new:=cells[a]|cells[b]):cells[t]=new
    return sorted(set(tuple(sorted(x)) for x in cells.values()))
def paired(rows):
    results={}
    for arm in ['JNI','circular']:
        for morph in [False,True]:
            def win(x):
                return x[0] and x[1] and (not morph or x[3])
            table=[0]*4
            by_host={}
            for r in rows:
                if not r['ppm']:continue
                k=int(win(r['methods']['K']))
                v=int(win(r['methods'][arm]))
                table[2*k+v]+=1
                tic=r['id'].split('-')[0]
                by_host[tic]=by_host.get(tic,0)+v-k
            assert sum(table)==48 and len(by_host)==6
            results[arm+('_morph' if morph else '')]=dict(neither_altOnly_KOnly_both=table,net_by_host=by_host)
    return results
def run():
    manifest=here/'pairs.txt'
    assert H(raw(manifest))=='27635009531811b9a128e0b19605f6116ccb70d08dfb84db20748cd6525d2511'
    protocol=Path('repair_audit/planet_hunter/INDEPENDENT_VALIDATION_PROTOCOL_20261224.md')
    assert H(raw(protocol))=='e623e9e8252f0477ac7b0094d38ae9e243d3c6a6834f1e84fc8d8010c9810075'
    pairs=read(here/'PAIRS.json')
    source=[product(row.split()) for row in manifest.read_text().splitlines()]
    targets=[t['tic'] for t in pairs['targets']]
    assert len(source)==12 and len(set(targets))==6 and len(set(q[0]['sha256'] for q in source))==12
    overlaps=[];edges=[];camera_edges=[]
    for (a,x,y),(b,u,v) in itertools.combinations(source,2):
        if a['tic']==b['tic'] or a['block'][:2]!=b['block'][:2]:continue
        cad,i,j=np.intersect1d(x,u,assume_unique=True,return_indices=True)
        if not len(cad):continue
        pair=[a['tic'],b['tic']]
        camera_edges.append(pair)
        detector=a['block']==b['block']
        if detector:edges.append(pair)
        shared=len(set(a['pixels'])&set(b['pixels'])) if detector else 0
        overlaps.append(dict(pair=pair,sector=a['block'][0],same_ccd=detector,pixel_overlap=shared,
            common_samples=len(cad),detrended_r=float(np.corrcoef(y[i],v[j])[0,1])))
    cat=Path('repair_audit/lot108')
    ps=read(cat/'ps.json')
    assert H(raw(cat/'ps.json'))=='15b47b255ccf59f30e0e3011e256ab2aa39a6e524c9d4b87c18aef4ec76d445c'
    assert ps['data']==[]
    clocks={str(r['tic']):r for r in read(here/'KNOWN.json')}
    eb=read(here/'PIXELS.json')['villanovaTicScreen']
    flags=dict(re.findall(r'HOST (\d+).*?flagged=(\d+)',(here/'transfer.txt').read_text(),re.S))
    assert set(targets)==set(flags)==set(eb)
    cases=[];ids=set()
    for tic in targets:
        q=dict(tic=tic,eb_screen=eb[tic],transfer_flags=int(flags[tic]))
        if tic in clocks:
            rec=clocks[tic]
            assert rec['covered'] and rec['comparison']['multiplier']==1
            q['clock_association']=True
        else:
            path=cat/(tic+'.exo')
            assert H(raw(path)) in ['243962acd02270efe79a1d0ebce614d3768c41704d29b1584705984c0597f82e', '47891c208a6f1a38fb27583a6d8e53e8c78cbb588031e25334f424585430bdef', '64b353efcb86c26acd7105947ef2e145420171806e9777031809adb0938cb2c0', 'e0b2317e402ea68a3297cf9a6b37d4d4443807b2e0a4107ede86f7751260287b'] and tic in ps['url']
            ext=read(path);info=ext['basic_info']
            assert info['tic_id']==tic and not info['confirmed_planets']
            matches=re.findall(r'Gaia DR3 (\d+)',info['star_names'])
            assert len(matches)==1 and matches[0] not in ids
            ids.add(matches[0])
            co=ext['coordinates']
            coord=[]
            for record,_,_ in source:
                if record['tic']!=tic:continue
                # Metadata discrepancy, no proper-motion correction or identity gate.
                a,b=np.radians([record['dec'],float(co['dec'])])
                d=math.radians(record['ra']-float(co['ra']))
                coord.append(math.degrees(2*math.asin(math.sqrt(math.sin((a-b)/2)**2+
                             math.cos(a)*math.cos(b)*math.sin(d/2)**2)))*3600)
            q.update(archived_metadata=H(raw(path)),gaia_dr3_metadata=matches[0],
                     angular_raw_arcsec=coord,counts={k:len(ext[k] or []) for k in ('tois','ctois','planet_parameters','stellar_companions')})
        # The experiment itself establishes development exposure. No external
        # whole-window negative adjudication or qualifying complete runner record.
        q['evidence']=dict(new_external=False,source=None,truth=False if tic in clocks else None,
                           coverage=None,block=None,whole=False,domain=None)
        q['eligible']=admitted(**q['evidence'])
        cases.append(q)
    units=sum(q['eligible'] for q in cases)
    assert units==0 and len(ids)==4
    old=read(here/'ANDROID.json')
    assert not old['full_worker'] and old['terminal_family_statistic'] is None
    critical=arithmetic()
    assert critical['checks'][0]['passes'] and not critical['checks'][1]['passes']
    return dict(protocol_sha256=H(raw(protocol)),products=[q[0] for q in source],common=overlaps,
                ccd_components=graph(targets,edges),camera_components=graph(targets,camera_edges),
                components_are_not_independence_certificates=True,cases=cases,paired=paired(pairs['cases']),
                independent_qualified=units,required=10000,threshold=None,validation_exceedances=None,
                boundary_synthetic_only=critical['checks'],gate_A='incomplete',gate_B='incomplete',
                gate_C='closed',gate_D='unexecuted',gate_E='closed',release_authorized=False)
if __name__=='__main__':
    print(json.dumps(run(),allow_nan=False,indent=2))
