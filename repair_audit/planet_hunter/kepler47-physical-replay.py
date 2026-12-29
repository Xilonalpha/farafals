#!/usr/bin/env python3
"""Frozen Kepler-47 b/c Q1-Q12 physical orbit extrapolation; no production inference."""
import argparse
import csv
import hashlib
import json
from dataclasses import dataclass, replace
from math import atan2, cos, pi, sin, sqrt
from pathlib import Path

import numpy as np
from scipy.integrate import solve_ivp
from scipy.optimize import brentq

# Orosz et al. 2012, Supplement §1.9 and Table S6, best-fitting column.
GM_SUN = 2.959122e-4  # AU^3 / day^2
GMA = GM_SUN * 1.043
Q = .3473
# Deliberately conservative cut after Q12, which was the last quarter fitted in 2012.
HOLDOUT_AFTER = 1051.0  # days, BJD - 2455000
PREDICT_TO = 1450.0
# Analysis horizon fixed independently of the 2019 event times.
SCAN_SPACING = .125  # days; halved for the numerical control


@dataclass(frozen=True)
class Orbit:
    period: float
    ecos: float
    esin: float
    inclination_deg: float
    node_deg: float
    conjunction: float
    epoch: float

    def state(self, t, mu):
        e = sqrt(self.ecos**2 + self.esin**2)
        omega = atan2(self.esin, self.ecos)
        # Equation of center inverted at the stated barycentric inferior conjunction.
        # The edge-on conversion f+omega=pi/2 is a stated approximation.
        f0 = pi / 2 - omega
        E0 = atan2(sqrt(1-e*e)*sin(f0), e+cos(f0))
        M = (E0 - e*sin(E0) + 2*pi*(t-self.conjunction)/self.period + pi) % (2*pi) - pi
        E = brentq(lambda x: x-e*sin(x)-M, M-e-1e-14, M+e+1e-14)
        a = (mu*(self.period/(2*pi))**2)**(1/3)
        r2 = a * np.array([cos(E)-e, sqrt(1-e*e)*sin(E)])
        v2 = a*2*pi/self.period/(1-e*cos(E)) * np.array([-sin(E), sqrt(1-e*e)*cos(E)])
        i = np.deg2rad(self.inclination_deg)
        O = np.deg2rad(self.node_deg)
        u = np.array([cos(O), sin(O), 0.])
        v = np.array([-cos(i)*sin(O), cos(i)*cos(O), sin(i)])
        rotate = np.stack((cos(omega)*u+sin(omega)*v, -sin(omega)*u+cos(omega)*v), axis=1)
        return rotate @ r2, rotate @ v2


def planet(period,k,h,i,node,t,epoch):
    esqrt = sqrt(k*k+h*h)
    return Orbit(period,k*esqrt,h*esqrt,i,node,t,epoch)


BINARY = Orbit(7.44837695,-.019778,-.0125,89.34,0.,-29.306346,-29.306346)
ORBITS = {
    'b': planet(49.514,-.094,.003,89.59,.10,-31.367,-30.784),
    'c': planet(303.158,-.350,-.237,89.826,1.06,246.985,246.6545),
}
R_PRIMARY = ((3*1.043/(4*pi*1.163))*1.98847e33)**(1/3)/1.495978707e13
RATIOS = {'b': .0283, 'c': .0439}
# Earlier paper's marginal widths only. One-at-a-time sensitivity, not a posterior.
SENSITIVITIES = {'b': {'period':.040,'conjunction':.011,'inclination_deg':.50,'node_deg':.58},
                 'c': {'period':.072,'conjunction':.016,'inclination_deg':.010,'node_deg':.50}}


def integrate_geometry(op, tolerance=1e-10, binary=BINARY, mass_a=GMA, mass_ratio=Q):
    mu = mass_a*(1+mass_ratio)

    def components(t):
        pos, vel = binary.state(t, mu)
        return (-mass_ratio/(1+mass_ratio)*pos, pos/(1+mass_ratio),
                -mass_ratio/(1+mass_ratio)*vel)

    def rhs(t, state):
        A, B, _ = components(t)
        ra, rb = state[:3]-A, state[:3]-B
        return np.r_[state[3:], -mass_a*ra/np.linalg.norm(ra)**3
                                -mass_a*mass_ratio*rb/np.linalg.norm(rb)**3]

    pos, vel = op.state(op.epoch, mu)
    sol = solve_ivp(rhs, (op.epoch,PREDICT_TO), np.r_[pos,vel],
                    method='DOP853',rtol=tolerance,atol=tolerance*.01,
                    max_step=BINARY.period/6,dense_output=True)
    if not sol.success:
        raise RuntimeError(sol.message)

    def geometry(t):
        state = sol.sol(t)
        A, _, velA = components(t)
        return state[:3]-A, state[3:]-velA

    return geometry


def predict(key, op, tolerance=1e-10, spacing=SCAN_SPACING, binary=BINARY, mass_a=GMA, mass_ratio=Q):
    geometry = integrate_geometry(op, tolerance, binary, mass_a, mass_ratio)

    def derivative(t):
        r, v = geometry(t)
        return float(r[:2] @ v[:2])

    rows = []
    left = max(op.epoch, HOLDOUT_AFTER)
    yl = derivative(left)
    for right in np.r_[np.arange(left+spacing,PREDICT_TO,spacing),PREDICT_TO]:
        yr = derivative(right)
        if yl < 0 <= yr:
            t = brentq(derivative,left,right,xtol=1e-11)
            r,_ = geometry(t)
            # Foreground conjunction; a separate disk-overlap check classifies transit geometry.
            if r[2]>0:
                rows.append(dict(t=float(t), rho=float(np.linalg.norm(r[:2])),
                                 overlaps=bool(np.linalg.norm(r[:2]) < R_PRIMARY*(1+RATIOS[key]))))
        left,yl = right,yr
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('table',type=Path)
    parser.add_argument('--sensitivity',action='store_true')
    args=parser.parse_args()
    outputs={}
    for key, op in ORBITS.items():
        coarse = predict(key,op,1e-9)
        fine = predict(key,op,2e-11,SCAN_SPACING/2)
        if len(coarse)!=len(fine) or [a['overlaps'] for a in coarse] != [a['overlaps'] for a in fine]:
            raise RuntimeError('numerical control changed event count or geometry')
        agreement=max(abs(a['t']-b['t'])*1440 for a,b in zip(coarse,fine))
        if agreement>0.1:
            raise RuntimeError(f'numerical integration/root control disagreed: {agreement} min')
        outputs[key]=dict(predictions=fine, solver_agreement_minutes=agreement)
        if args.sensitivity:
            changes={}
            for name, delta in SENSITIVITIES[key].items():
                offsets=[]
                for sign in (-1,1):
                    alt=predict(key,replace(op,**{name:getattr(op,name)+sign*delta}))
                    paired=[]
                    for base in (row for row in fine if row['overlaps']):
                        matches=[row for row in alt if abs(row['t']-base['t']) < .02*op.period]
                        paired.append(dict(base_bjd=base['t'], matches=len(matches), **(
                            dict(delta_minutes=(matches[0]['t']-base['t'])*1440,
                                 overlaps=matches[0]['overlaps']) if len(matches)==1 else {})))
                    offsets.append(dict(sign=sign, matched_geometry=paired))
                changes[name]=offsets
            outputs[key]['one_at_a_time_not_posterior']=changes

    # Load measurements only after producing all predictions, cannot recenter.
    # Require the exact archived derived table; no model columns are used.
    payload=args.table.read_bytes()
    if hashlib.sha256(payload).hexdigest()!=EXPECTED_TABLE:
        raise ValueError('Kepler-47 timing table does not match the archived pin')
    with args.table.open() as f:
        rows=list(csv.DictReader(f,delimiter='\t'))
    for key, result in outputs.items():
        obs=[r for r in rows if r['planet']==f'Kepler-47 {key}'
             and HOLDOUT_AFTER<float(r['measured_bjd_minus_2455000'])<=PREDICT_TO]
        # Fixed bound: unambiguous single conjunction within 2% of the 2012 period.
        # This is association for scoring only, not a search at the measured midtime.
        comparisons=[]
        used=set()
        for row in obs:
            measured=float(row['measured_bjd_minus_2455000'])
            found=[(i,x) for i,x in enumerate(result['predictions'])
                   if abs(x['t']-measured) < .02*ORBITS[key].period]
            result_row=dict(cycle=int(row['cycle']), observed=measured,
                            observed_error_min=float(row['error_minutes']))
            if len(found)==1 and found[0][0] not in used:
                i,x=found[0]
                used.add(i)
                result_row.update(predicted=x['t'], geometric_overlap=x['overlaps'],
                                  residual_minutes=(measured-x['t'])*1440)
            comparisons.append(result_row)
        result['held_out']=comparisons
    print(json.dumps(dict(analysis='Newtonian restricted three-body, Q1-Q12 frozen; timing only',
                          timing_table_sha256=EXPECTED_TABLE, cutoff=HOLDOUT_AFTER, horizon=PREDICT_TO,
                          results=outputs),indent=2,allow_nan=False))


EXPECTED_TABLE = '7340678e4ee12d7a4a7bc6ab9083335bc98f0c3994b2a2dbec316a5f5dfde061'
if __name__=='__main__':
    main()
