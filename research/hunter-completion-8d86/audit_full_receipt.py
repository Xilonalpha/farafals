"""Independent readback of actual public single-target custody. Not a FAP estimate.
Reuses the validated ordinal-state classifier without creating new score transforms.
"""
import sys,struct,hashlib,math,zlib,json
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parent.parent/"hunter-replay-741"))
from reconstruct import H,raw,read,classify_local_grid
if not __debug__: raise RuntimeError('Assertions required')

def grid(root,g):
    n=g['requestedGridPoints']; assert n>1 and g['completedGridPoints']==n and g['remainingGridPoints']==0 and g['executed']
    r,c=g['orderedScoreReadback'],g['windowCountCheckpointEvidence']; h=c['rawStatusArchive']
    sm,sc=r['commitManifestSha256'],r['spectrumBytesSha256']; wc,ws=h['statusCommitSha256'],h['statusBytesSha256']
    sid=H(f'HUNTER_BLS_RETAINED_RAW_V1\n{sm}\n{sc}'.encode()); wid=H(f'HUNTER_BLS_RETAINED_WINDOW_COUNTS_V1\n{sid}\n{wc}\n{ws}'.encode())
    assert sid==r['rawArchive']['identitySha256']==h['scoreArchiveIdentitySha256'] and wid==h['identitySha256']
    def fetch(folder,ident): return raw(root/folder/ident[:2]/(ident+'.bin'))
    b=fetch('ordered-grid-v1',sid); u=fetch('ordered-window-counts-v1',wid); m,s=b[:108],b[108:]
    assert len(b)==108+8*n and len(u)==104+12*n and H(m)==sm==c['scoreManifestSha256']
    assert H(s)==sc and H(u[:104])==wc and H(u[104:])==ws and H(m[:76])==m[76:].hex() and H(u[:72])==u[72:104].hex()
    key,num,done,idx,peak,start,width,depth,crc=struct.unpack('>32siiidiidq',m[:76]); assert num==done==n and zlib.crc32(s)==crc
    head=key+struct.pack('>i',n); ordered=hashlib.sha256(b'HUNTER_BLS_ORDERED_ORDINAL_SCORE_V1\n'+head)
    chain=hashlib.sha256(b'HUNTER_BLS_WINDOW_COUNT_ORDER_V1\n'+head).digest()
    for i in range(n):
        word=struct.pack('>i',i)+s[8*i:8*i+8]; ordered.update(word); chain=hashlib.sha256(chain+word+u[104+12*i:116+12*i]).digest()
    assert ordered.hexdigest()==r['ordinalScoreSha256'] and chain.hex()==c['statusOrderSha256'] and u[:72]==b'HWC1'+bytes.fromhex(sm)+struct.pack('>i',n)+chain
    values=list(struct.unpack('>'+str(n)+'d',s)); counts=list(struct.iter_unpack('>iii',u[104:])); state=classify_local_grid(values,counts,idx,peak,g['phaseBins']*g['maxWidthBins'])
    for k in ('positiveFiniteOrdinals','estimableZeroOrdinals','noEstimableWindowOrdinals'): assert state[k]==c[k]
    finite=sum(x[0] for x in counts); assert finite==c['finiteInformationWindows'] and c['unknownOrdinals']==c['untrustworthyOrdinals']==0
    assert peak==r['engineRawMaximumConvention']
    if peak>0: assert g['maximumBlsSignalResidue']==peak and r['firstMaximumOrdinal']==idx
    total=sum(values); mean=total/n; sd=math.sqrt(sum((x-mean)**2 for x in values)/n)
    sde=(peak-mean)/sd if sd>1e-12 and peak>mean else 0.
    if g['uncensoredBlsSde'] is not None: assert math.isclose(sde,g['uncensoredBlsSde'],rel_tol=1e-10,abs_tol=1e-10)
    return dict(passNumber=g['pass'],band=g['band'],periods=n,finiteWindows=finite,sde=sde,scoreArchive=sid,statusArchive=wid,**state)

def audit(root,tic=15363900):
    expected_by_tic={15363900:{"tess2019085135100-s0010-0000000015363900-0140-s_lc.fits":"9eb1387ea84ed9f0f1685a7ca2b09aac3a0fd2b9e9a12b5cccbe7c2fc1649449","tess2019112060037-s0011-0000000015363900-0143-s_lc.fits":"ab7a076a8b54e87df0713fd03d01e735bfec9a0725669e8a67d2aa16b9b2f2c8"},231717326:{"tess2025258001959-s0097-0000000231717326-0294-s_lc.fits":"61a13ceec87a798672226313b6d3cec7ac5ccde678fe853cc06d91db75eb1ad1","tess2025312202959-s0098-0000000231717326-0298-s_lc.fits":"0c1ce476ab35198f76d8ca942db0062d24d03e47ea69fde45e12893440b01275"}}
    expected_by_tic[259377017]={"tess2025258001959-s0097-0000000259377017-0294-s_lc.fits":"df9060a10df871b739cbe85e32664d163b809668199d91b81043fd802467e61a","tess2025312202959-s0098-0000000259377017-0298-s_lc.fits":"c2409020fcc0f7b0f392be5223e1da6574a075dd1f3a224f669d1dc5d1883ace"}
    assert tic in expected_by_tic
    manifest=read(root/'manifest.json'); record=read(root/'terminal-receipt.json')
    assert manifest['schema']=='HUNTER_PRIVATE_RESEARCH_TERMINAL_CUSTODY_V1' and record['tic']==tic and record['event']=='CURSOR_COMMITTED'
    assert manifest['terminalReceiptSha256']==H(raw(root/'terminal-receipt.json')) and not manifest['calibrationEligible'] and manifest['completeFamilyMaximum'] is None
    known={}; total=0
    for f in manifest['files']:
        p=f['path']; q=root/p; parts=Path(p).parts
        assert p not in known and parts and not Path(p).is_absolute() and '..' not in parts
        assert q.resolve().is_relative_to(root.resolve()) and q.is_file() and not any((root/Path(*parts[:i])).is_symlink() for i in range(1,len(parts)+1))
        x=raw(q); assert 0<len(x)==f['bytes'] and H(x)==f['sha256']; known[p]=f; total+=len(x)
    assert set(known)|{'manifest.json','research-progress-v1'}=={str(p.relative_to(root)) for p in root.rglob('*') if p.is_file()}
    prefix,ledger=raw(root/'research-progress-v1').split(b'\n',1); assert H(ledger)==prefix.decode('ascii')
    state=json.loads(ledger); assert state['tic']==tic and state['schema']=='HUNTER_PROGRESS_V1'
    assert len({x['path'] for x in state['files']})==len(state['files']) and all(known[x['path']]==x for x in state['files'])
    assert sum(x['bytes'] for x in state['files'])==state['bytes'] and total+len(raw(root/'manifest.json'))+len(raw(root/'research-progress-v1'))<=state['cap']
    assert state['fits']==manifest['fitsByFilename'] and state['abi']==manifest['researchNativeAbiSha256']
    expected=expected_by_tic[tic]
    assert state['fits']==expected and {x['filename']:x['sha256'] for x in record['verifiedProducts']}==expected
    assert all(known['fits/'+h+'.fits']['sha256']==h for h in expected.values())
    reviews=set(record['unpromotedEvidenceSha256']); assert len(reviews)==len(record['unpromotedEvidenceSha256'])
    for h in reviews: assert known[f'reviews/{h[:2]}/{h}.json']['sha256']==h
    roster=record['selectedPlan']['operationalRosterIdentity']['identitySha256']; assert known[f'rosters/{roster}.roster']['sha256']==roster
    rows=[grid(root,g) for g in record['completedGrids']]; assert len(rows)==manifest['verifiedGridCount']>0
    assert len({(r['passNumber'],r['band']) for r in rows})==len(rows)
    native=[]
    for j in manifest.get('nativeStatusRosters',[]):
        journal=j['rankJournalIdentitySha256']; assert state['ranks'][journal]==j and j['abiSha256']==state['abi']
        assert len(j['sidecars'])==j['requestedRanks']
        periods=[]; measured=unresolved=0
        for k,r in enumerate(j['sidecars'],1):
            assert known[r['path']]['sha256']==r['sha256']; t=read(root/r['path'])
            assert t['rank']==r['rank']==k and t['rankJournalIdentitySha256']==journal and t['aSealSha256']==r['aSealSha256']
            assert H(t['aSealPayload'].encode())==t['aSealSha256'] and H(t['originalResearchReceiptPayload'].encode())==t['originalResearchReceiptSha256']
            periods.append(str(t['trialPeriodBits']))
            if t['rawScoreBits'] is not None:
                assert t['originalRawWords']==t['legacyRawWords'] and t['rawScoreBits']==t['originalRawWords'][0]
                measured+=1
            elif t['status'] not in ('NO_ESTIMABLE_WINDOW','NO_DIP_ELIGIBLE_WINDOW'): unresolved+=1
        assert H('\n'.join(periods).encode())==j['orderedRequestedPeriodBitsSha256'] and measured==j['measuredRanks'] and unresolved==j['unresolvedRanks']
        native.append(dict(requested=j['requestedRanks'],measured=measured,unresolved=unresolved))
    coherent=[]
    for c in manifest['coherentOriginalGridRosters']:
        rev=c['reviewReceiptSha256']; assert rev in reviews and state['coherent'][rev]==c and known[c['path']]['sha256']==c['sha256']
        b=raw(root/c['path']); magic,n,d,origin,f0,df=struct.unpack('>4siiddd',b[:36]); assert magic==b'COH1' and n==c['records'] and n>0 and d>0 and f0>0 and df>0
        assert all(math.isfinite(x[0]) and x[0]>0 for x in struct.iter_unpack('>d',b[36:36+8*d]))
        words=list(struct.iter_unpack('>dqq',b[36+8*d:])); assert len(words)==n and all(math.isfinite(v) and v>=0 and 0<=f<=512*d and 0<=z<=512*d and f+z<=512*d and (v==0 or f>0) for v,f,z in words)
        finite=sum(f for v,f,z in words); bad=sum(z for v,f,z in words); assert finite==c['finite'] and bad==c['nonrepresentable']
        maximum=max(v for v,f,z in words) if finite and not bad else None; assert maximum==c['maximum']; coherent.append(dict(periods=n,finiteInformation=finite,unresolved=bad,maximum=maximum))
    endpoint=record['terminalFamilyEndpoint']; assert endpoint['completeFamilyMaximum'] is None and not endpoint['calibrationEligible']
    return dict(scope='ACTUAL_PUBLIC_SINGLE_TARGET_RAW_CUSTODY_RECONSTRUCTION_NOT_FAP',receipt=manifest['terminalReceiptSha256'],files=len(known),bytes=total,grids=rows,native=native,coherent=coherent,workerDecision=record['workerScientificDecision'],terminalStatus=endpoint['status'],unresolvedLanes=len(endpoint['unresolvedLanes']),reasons=endpoint['reasons'],completeFamilyMaximum=None,calibrationEligible=False)
if __name__=='__main__': print(json.dumps(audit(Path(sys.argv[1]),int(sys.argv[2]) if len(sys.argv)>2 else 15363900),indent=2,allow_nan=False))

