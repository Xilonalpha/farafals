"""Combine the previously verified geometry ceiling with prospective mixture CI. Exact rationals only for the no-go certificate; nothing astronomical scored."""
from pathlib import Path
from fractions import Fraction as F
import hashlib,json,math
D=Path(__file__).resolve().parent
geometry=(D.parent/'design-capacity/MISSION_CAPACITY_RESULT.json').read_bytes()
assert hashlib.sha256(geometry).hexdigest()=='1dfebb4d2d46939d87f1878616c5691ad83eb2b0af87f52aaadfb4cae95c899c'
# No new geometry optimization or public archive fetch. Existing ceilings,
# not evidence of independence or feasibility of attaining those counts.
alpha=F(1,40);rate=F(1,100);delta=alpha/2

def minimum_n(L: F, d: F):
 a,b=0,1
 while (1-rate*L)**b>d:b*=2
 while a+1<b:
  m=(a+b)//2
  if (1-rate*L)**m<=d:b=m
  else:a=m
 assert (1-rate*L)**b<=d<(1-rate*L)**(b-1)
 return b
rows=[]
for L in [F(1,20),F(1,10),F(1,4),F(1,2),F(3,4),F(9,10),F(1)]:
 n=minimum_n(L,delta)
 rows.append({'certified_prevalence_lower_design':str(L),'minimum_independent_n_best_case_zero_at_98_75pct':n,'twice_n':2*n,'reference_matching_233_enough_for_one':233>=n,'native_upper_880_enough_for_one':880>=n,'native_upper_880_enough_for_two':880>=2*n})
# For the separate mixed calibration and validation phases + shared prevalence
# audit, suppose an all-success audit of m<=N is drawn among these N units;
# give the method every advantage: zero exceedances in both phases, m=N.
# CP lower prevalence L=delta_a^(1/m) <= delta_a^(1/N). For k=0, each tail
# confidence error e_i >= (1-.01 L)^n_i. AM-GM and n_c+n_v<=N yield
# delta_a+e_c+e_v >= x^N+2(1-.01 x)^(N/2), x=delta_a^(1/N).
# For N even the convexity tangent proves a lower bound over every x in [0,1]
# without numerical optimization or assuming equal allocation.
tangents=[]
for N,x in [(872,F(989797,1000000)),(880,F(989845,1000000)),(896,F(989937,1000000))]:
 h=N//2;f=x**N+2*(1-rate*x)**h;der=N*x**(N-1)-2*h*rate*(1-rate*x)**(h-1)
 ends=[f-der*x,f+der*(1-x)];lb=min(ends)
 # Report exact integer comparisons by floor scaled bound; no float decision.
 nano=(lb.numerator*10**12)//lb.denominator;assert F(nano,10**12)<=lb<F(nano+1,10**12)
 tangents.append({'capacity':N,'tangent_x':str(x),'f_at_x':float(f),'derivative_at_x':float(der),'global_tangent_lower_bound_floor_1e12':nano,'certified_lower_bound':float(F(nano,10**12)),'strictly_above_joint_error_budget':lb>alpha,'exact_positive_gap_floor_1e12':((lb-alpha).numerator*10**12)//(lb-alpha).denominator})
assert tangents[0]['strictly_above_joint_error_budget'] and tangents[1]['strictly_above_joint_error_budget']
# With a perfect *known, not estimated* prevalence and no audit cost, native
# capacity is only just above two zero-event 1% samples (hypothetical).
perfect=minimum_n(F(1),delta)
result={'scope':'UNADOPTED_DESIGN_CAPACITY_FEASIBILITY_NOT_FAP','prior_geometry_SHA256':hashlib.sha256(geometry).hexdigest(),'confidence_joint':'97.5%','target':'1%','strict_reference_matching':233,'native_normal_capacity_upper':872,'native_generous_capacity_upper':880,'ffi_capacity_upper_different_cadence_not_interchangeable':896,'best_case_one_phase_rows':rows,'known_perfect_prevalence_two_phase_minimum':2*perfect,'unknown_prevalence_joint_all_success_capacity_tangent_certificates':tangents,'conditions':'Only the hypothetical CP+Bonferroni proposed design with two separately evaluated mixed samples, a shared prevalence audit within total geometric capacity and simultaneous 97.5% confidence; not a theorem about every possible design or actual astronomical independence. FFI not accepted. No change to frozen original protocol.','calibrationEligible':False,'fap':None,'protectedAccess':False}
b=(json.dumps(result,sort_keys=True,indent=2,allow_nan=False)+'\n').encode();out=D/'CAPACITY.json';assert not out.exists() or out.read_bytes()==b;out.write_bytes(b)
print(json.dumps(tangents,indent=2)); print(json.dumps(rows,indent=2)); print('SHA',hashlib.sha256(b).hexdigest())
