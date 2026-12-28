"""Second, typed reduction of the five public Runner traces, no promotion or tail inference."""
import re,json,sys,struct,math,hashlib
from decimal import Decimal
from pathlib import Path
from catalog_audit import H,raw,read,old,root,fits,flatten,kernel,mask,ranks,coherent
if not __debug__:raise RuntimeError('Assertions required')
def canonical(x):
    h=hashlib.sha256()
    def n(i):h.update(struct.pack('>i',i))
    def t(s):
        b=s.encode()
        n(len(b))
        h.update(b)
    def visit(x):
        if x is None:h.update(b'\0')
        elif isinstance(x,dict):
            h.update(b'\1')
            n(len(x))
            for k in sorted(x,key=lambda s:s.encode('utf-16be')):
                t(k)
                visit(x[k])
        elif isinstance(x,list):
            h.update(b'\2')
            n(len(x))
            for e in x:visit(e)
        elif type(x) in (float,int):
            h.update(b'\3')
            assert math.isfinite(x)
            t('0' if not x else str(Decimal(str(x)).normalize()))
        elif isinstance(x,bool):h.update(b'\4'+bytes([int(x)]))
        elif isinstance(x,str):
            h.update(b'\5')
            t(x)
        else:raise ValueError(type(x))
    visit(x)
    return h.hexdigest()
def details(decision):
    s=raw(decision).decode()
    out={}
    for m in re.finditer(r'"detail":',s):
        data,j=json.JSONDecoder().raw_decode(s,m.end())
        out[H(s[m.end():j].encode())]=data
    return out
def lanes(d,payloads):
    trace=d['trace']
    assert trace['completeFamilyStatus']=='UNRESOLVED_NOT_FULL_WORKER'
    assert trace['completeFamilyMaximum'] is None and d['fap'] is None and not d['fullWorker'] and not d['promotion']
    key=lambda q:(q['pass'],q['lane'])
    indexed={key(q):q for q in trace['lanes']}
    assert len(indexed)==len(trace['lanes'])
    last={}
    for i,r in enumerate(trace['transitions'],1):
        assert r['ordinal']==i and key(r) in indexed
        last[key(r)]=r
    assert last.keys()==indexed.keys()
    details=0
    for k,item in indexed.items():
        end=last[k]
        assert item['status']==end['status'] and 'UNRESOLVED' not in end['status']
        if 'detail' in item:
            assert payloads.get(end['detailSha256'])==item['detail'], k
            if k[1] in ('RESIDUAL_CONTINUATION','PASS_BRANCH_END'):
                assert canonical(item['detail'])==end['detailCanonicalSha256V1'], k
            details+=1
        else:assert 'detailSha256' not in end
    return indexed,details
def extract(folder,expected,fold):
    tic=str(expected['tic'])
    decision=folder/(tic+'-resume')/'decision.json'
    assert H(raw(decision))==expected['decision']
    d=read(decision)
    assert str(d['tic'])==tic
    trace=d['trace']
    by,typed=lanes(d,details(decision))
    case=folder/tic
    files=list((case/'hunter-unpromoted-v1').rglob('*.json'))
    assert len(files)==len(d['reviews']) and {H(raw(p)) for p in files}==set(d['reviews'])
    assert all(H(raw(p))==p.stem for p in files)
    data=[s.split() for s in (old/'pairs.txt').read_text().splitlines() if s.split()[0]==tic]
    assert [r['sha256'] for r in d['products']]==[l[2] for l in data]
    a,b=[flatten(fits(l)[0],None) for l in data]
    joint=coherent(a,b,case)
    scores={}
    def add(passno,kind,ordinal,value):
        k=f'{passno}:{kind}:{ordinal}'
        assert k not in scores and value>=0 and math.isfinite(value)
        scores[k]=value
    add(1,'COHERENT_GAIN',1,joint['peak'])
    assert len(d['grids'])==len(expected['grids'])
    for g,q in zip(d['grids'],expected['grids'],strict=True):
        assert q['band']==g['band'] and g['pass']==q.get('search_pass',1)
        assert q['periods']==g['completedGridPoints']==g['requestedGridPoints']
        assert by[g['pass'],g['band']]['status']=='GRID_RETURNED_COMPLETE'
        assert math.isclose(q['peak'],g['maximumBlsSignalResidue'],rel_tol=1e-10)
        assert canonical(g['gridExecutionScope'])==g['gridExecutionScopeSha256']
        add(g['pass'],g['band'],1,g['maximumBlsSignalResidue'])
    rank_counts=[]
    rows=[*d['results'],d['unvetted']]
    assert len(rows)==trace['declaredPasses']==d['unvetted']['pass']
    for i,rec in enumerate(rows,1):
        for native,label in [(True,'ASTROPY_REFIT'),(False,'ALTERNATE_REFIT')]:
            entry=by[i,label]
            if entry['status']=='NOT_APPLICABLE_TO_NOMINATION_POLICY':
                assert i==1 and len(rows)==2 and not native
                continue
            assert entry['status']=='RANKS_RETURNED'
            detail=entry['detail']
            group=rec['astropyBls']['trialOutcomes'] if native else rec['alternateRankOutcomes']
            assert len(group)==detail['requested']==detail['returned']
            record=ranks(a,b,fold,group,native)
            rank_counts.append(dict(search_pass=i,lane=label,**record))
            for item in group:
                ident=detail['discoveryScoreEvidence']['rankJournalIdentitySha256']
                assert item['rankJournalIdentitySha256']==ident
                s=item['discoveryScore']
                assert s['scoreStatus']=='FINITE_UNCENSORED_SCORE' and not s['usesHoldoutFlux']
                assert s['rawScoreBits']==str(struct.unpack('>q',struct.pack('>d',s['rawScore']))[0])
                add(i,s['lane'],item['rank'],s['rawScore'])
        if i<len(rows):
            assert by[i,'PASS_BRANCH_END']['status']=='RESIDUAL_CONTINUES'
            a,b=[mask(x,rec['period'],rec['epoch'],rec['duration']) for x in (a,b)]
        else:assert by[i,'PASS_BRANCH_END']['status']=='WORKER_BRANCH_RETURNED'
    values=json.dumps(scores,sort_keys=True,separators=(',',':'),allow_nan=False).encode()
    return dict(tic=tic,decision=expected['decision'],passes=len(rows),transitions=len(trace['transitions']),
        returned_lanes=len(by),hashed_final_details=typed,grids=len(d['grids']),coherent=joint,review_files=len(files),
        refits=rank_counts,raw_vector=H(values),values=scores,maximum=None)
def run(work,base):
    fold=kernel(work/'fold.so')
    refs=read(root/'RESTART_FIXED.json')['cases'][:-1]
    result=[extract(base/'restart',r,fold) for r in refs]
    result.append(extract(base/'integrated',dict(tic=388104525,**read(root/'INTEGRATED.json')['readback']),fold))
    assert len(result)==5
    sample=read(base/'integrated/388104525-resume/decision.json')
    for change in range(3):
        q=json.loads(json.dumps(sample))
        if change==0:q['trace']['transitions'].pop()
        if change==1:q['trace']['lanes'][4]['detail']['spentWork']+=1
        if change==2:q['trace']['lanes'].append(q['trace']['lanes'][0])
        try:lanes(q,details(base/'integrated/388104525-resume/decision.json'))
        except AssertionError:continue
        raise AssertionError('mutated trace admitted')
    total={k:sum(r[k] for r in result) for k in ['passes','transitions','returned_lanes','hashed_final_details','grids','review_files']}
    for lane in ['ASTROPY_REFIT','ALTERNATE_REFIT']:
        total[lane]=sum(a['requested'] for r in result for a in r['refits'] if a['lane']==lane)
    total['raw_values']=sum(len(r['values']) for r in result)
    return dict(scope='Public diagnostic vectors, dimensions not exchangeable',total=total,mutation_rejections=3,
                complete_worker=False,independent_lane_references=False,terminal=None,records=result)
if __name__=='__main__':print(json.dumps(run(*map(Path,sys.argv[1:])),allow_nan=False,indent=2))
