#!/usr/bin/env python3
"""Independent dense GLS comparison; all samples here are synthetic numerical controls."""
import argparse
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import numpy as np
from scipy.integrate import quad
from scipy.linalg import solve_triangular

ROOT = Path(__file__).resolve().parents[2]
ENGINE = ROOT / "app/src/main/java/com/synthesis/engine/xilon"

def profile(t, shape, width):
    period, epoch, duration = shape
    reduced = (t-epoch+period/2) % period - period/2
    ramp = .15*duration
    # Quad solves integrals in exposure-relative coordinates, not by using the Kotlin formula.
    contacts = np.array([-.5,-.35,.35,.5])*duration
    split = [(c-reduced)/width for c in contacts if abs((c-reduced)/width)<.5]
    return quad(lambda z: np.clip((duration/2-abs(reduced+z*width))/ramp,0,1),
                -.5,.5,points=split,epsabs=1e-13)[0]

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--kotlinc", default="kotlinc")
    opts = parser.parse_args()
    rng = np.random.default_rng(20261221)
    a, b = (.81,.25,.10), (1.62,.26,.08)
    count = 0
    inp = []
    expected = []
    for width in (.00023148148148,.00138888888889,.02083333333333):
        for corr_time in (.0006,.03,3.0):
            for amplitude in (0.,.0004,.003):
                count += 1
                t = 3200 + np.cumsum(rng.uniform(.002,.045,120))
                t[61:] += .57
                t[95:] += .19
                origin = t[0]
                x = np.array([[1., v-origin, -profile(v,a,width), -profile(v,b,width)] for v in t])
                var = np.square(rng.uniform(.00012,.00037,len(t)))
                c = amplitude**2 * np.exp(-abs(t[:,None]-t[None,:])/corr_time) + np.diag(var)
                L = np.linalg.cholesky(c)
                y = x @ [.003,.0004,.02,75e-6] + L @ rng.normal(size=len(t))
                xx = solve_triangular(L,x,lower=True)
                yy = solve_triangular(L,y,lower=True)
                beta = np.linalg.lstsq(xx,yy,rcond=None)[0]
                sem = np.sqrt(np.linalg.inv(xx.T@xx)[3,3])
                expected.append(np.r_[beta,sem])
                inp.append((*a,*b,width,amplitude,corr_time,len(t)))
                inp.extend(zip(t,y,1/var))
    with TemporaryDirectory() as work:
        jar = Path(work)/"dense.jar"
        subprocess.run([opts.kotlinc,
            ENGINE/"HunterJointTransitDiagnostic.kt",ENGINE/"HunterCorrelatedTransitDiagnostic.kt",
            Path(__file__).with_name("DenseOuOracleReplay.kt"),"-include-runtime","-d",jar],check=True)
        wire = str(count)+"\n"+"\n".join(" ".join(map(str,row)) for row in inp)+"\n"
        run = subprocess.run(["java","-jar",jar],input=wire,text=True,capture_output=True,check=True)
    got = np.array([[float(x) for x in line.split()] for line in run.stdout.splitlines()])
    expected = np.array(expected)
    np.testing.assert_allclose(got,expected,rtol=1e-9,atol=1e-12)
    print(f"Dense Cholesky + independent quadrature: {count} cases x 120 rows; max absolute differences "
          f"(baseline, slope/day, primary depth, secondary depth, conditional error) "
          f"{np.max(np.abs(got-expected),axis=0).tolist()}")

if __name__ == "__main__":
    main()
