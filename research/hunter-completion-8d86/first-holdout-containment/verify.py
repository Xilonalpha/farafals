"""Audit exact source of the first-holdout containment lemma. No new data."""
import hashlib,json,re,sys
from pathlib import Path
pins={
'runner':'b86a8337583276d374931bcd3bf751d26fc3a7c45e2bf20da5aa4f40292d2795',
'residuals':'8f09a2beb4f923ac7951571ff44aca6807d6295d97d51b3f707d2b16bb89fdb8',
'policy':'b19ec47893541522ac2d6e658648d559d7723b7f4a30e2311f04bb9f8c67bb80'}
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def line(text,s):
    assert text.count(s)==1, s
    return text[:text.index(s)].count('\n')+1
def check(runner,residuals,policy,receipts):
    paths={'runner':runner,'residuals':residuals,'policy':policy}
    assert all(sha(p)==pins[n] for n,p in paths.items())
    s=runner.read_text();r=residuals.read_text();p=policy.read_text()
    start=s.index('    private suspend fun classify(')
    stop=s.index('    private suspend fun screenMono(',start)
    classify=s[start:stop]
    assert len(re.findall(r'(?m)^\s*if \(failure == null\) rows \+= JSONObject\(\)',classify))==1
    assert len(re.findall(r'(?m)^\s*val rows = mutableListOf<JSONObject>\(\)',classify))==1
    assert len(re.findall(r'\brows\s*\+=|\brows\.(?:add|addAll|clear|remove)\(',classify))==1
    probes={
      'starts_empty':'val rows = mutableListOf<JSONObject>()',
      'first_pass':'var pass = 1',
      'period_window_uses_B_span':'val standard = HunterResiduals.periodWindow(baseline, spanB, pass)',
      'standard_A_search':'val (bls, completeCount, key) = scanWindow(standard, shortReview = false)',
      'A_qualification':'if (!qualifies(bls, standard))',
      'fixed_ephemeris':'val local = HunterEphemeris(p.tic, bls.bestPeriodDays, bls.bestEpochBtjd, bls.transitDurationHours)',
      'B_gate_failure':'!HunterResiduals.passesRepeat(pass, held) ->',
      'native_continue_only_on_no_failure':'else failure == null',
      'stop_before_append':'if (!canContinue) {',
      'only_candidate_append':'if (failure == null) rows += JSONObject()',
      'native_mask_A':'// In the blind campaigns the residual series is defined solely by the',
      'increment':'pass++',
      'prehistory_count':'val preHistoryEligible=result?.rows?.count{row ->',
      'history_can_only_filter':'val saved = result.rows.filter { candidate ->',
      'notification_from_saved':'saved.filter { row ->'
    }
    # Preserve exact lines so the reasoning is independently checkable.
    positions={k:line(s,v) for k,v in probes.items()}
    keylist=list(probes)[:12]
    assert [positions[k] for k in keylist]==sorted(positions[k] for k in keylist)
    assert 'return terminal(reason,evidence)' in classify[classify.index('if (!canContinue) {'):classify.index('if (failure == null) rows += JSONObject()')]
    assert ('val canContinue = if (campaign == HunterDiscoveryCampaign.INDEX_ROSTER)' in classify and
            'HunterResiduals.canMask(maskEligibleMatches.any { it.second.multiplier == 1 } || uniqueEarlierAlias != null, failure == null)\n                else failure == null' in classify)
    assert 'scanBoxLeastSquares(residualA, wanted.minimum, wanted.maximum,' in classify
    assert 'require(campaign != HunterDiscoveryCampaign.SINGLE_DIP_REVIEW)' in classify
    assert 'return Search(HunterStatus.of(kind), rows.toList(), completedGrids.toList(), evidence,' in classify
    assert 'PlanetHunterPolicy.repeatPass(held.status, held.covered, held.supported, held.hasControlCoverage, held.control) &&' in r
    assert 'coveragePass(pass, held.covered)' in r and 'if (pass == 1) 3 else 4' in r
    assert 'status == "REPEATED" && covered >= 3 && supported == covered && controlsCovered && control == 0' in p
    # Finite logical model: allow arbitrary downstream outcomes and stop masks.
    # This is the structural implication, not a null distribution or false alarm measurement.
    import itertools as it
    cases=0
    for bits in it.product([0,1],repeat=12):
        # Four passes, each A eligibility/B repetition/other numerical gates.
        any_candidate=False
        for i in range(4):
            a,b,o=bits[3*i:3*i+3]
            if not (a and b and o):break
            any_candidate=True
        assert not any_candidate or bits[1]==1
        cases+=1
    # Counterexample is allowed by INDEX_ROSTER: first gate fails but earlier
    # catalogue mask authorises continued pass, later gate passes. No claim
    # that the counterexample has occurred in a real run.
    excluded_index_counterexample={'first_B_repeat':False,'first_trusted_earlier_mask':True,'second_pass_all_gates':True}
    out=[]
    for f in receipts:
        raw=json.loads(f.read_bytes());lanes=raw['analysisLaneTrace']['lanes']
        picked={}
        for lane in lanes:
            if lane.get('pass')==1 and lane['lane'] in ['STANDARD_FIXED_B_AND_MORPHOLOGY','RESIDUAL_CONTINUATION','PREHISTORY_CANDIDATE']:
                d=lane.get('detail') or {}
                picked[lane['lane']]={'status':lane['status'],**{k:d[k] for k in ('B_status','B_covered','B_supported','gateFailure','alertEligible','reason') if k in d}}
        out.append({'previous_public_receipt_sha256':sha(f),'campaign':raw['campaign'],'candidate_count':raw['workerCandidateCountBeforeHistory'],'eligible_count':raw['preHistoryOperationalAlertEligibleCount'],'first_pass':picked})
    return {'scope':'SOURCE_CONTAINMENT_OF_FIXED_POLICY_GLOBAL_NULL_ALERT_EVENT_NOT_MAXIMUM_CALIBRATION','pins':pins,'runner_lines':positions,
            'conditional_policy_logic_cases':cases,'excluded_index_counterexample':excluded_index_counterexample,
            'prior_public_development_receipts':out,'actual_independent_null_count':0,'actual_fap':None,'protocol_changed':False}
if __name__=='__main__':
    print(json.dumps(check(*(Path(x) for x in sys.argv[1:4]),[Path(x) for x in sys.argv[4:]]),indent=2))
