#!/usr/bin/env python3
"""Check unchanged TLS windows with NASA stellar mass/radius only. No holdout I/O."""
import argparse
import csv
from importlib.machinery import SourceFileLoader
from importlib.util import module_from_spec, spec_from_loader
from importlib.metadata import version
import math
from pathlib import Path
import warnings

from transitleastsquares import period_grid, tls_constants

HERE = Path(__file__).resolve().parent
LOADER = SourceFileLoader("coherent_reader", str(HERE / "replay-coherent-matched.py"))
base = module_from_spec(spec_from_loader(LOADER.name, LOADER))
LOADER.exec_module(base)

# Exact NASA PSCompPars snapshot values, independent of planet's period/epoch.
STELLAR = {
    "377064495": ("TOI-561 b", .806, .843, "2024MNRAS.535.2763P"),
    "388857263": ("Proxima Cen b", .1221, .141, "2025A&A...700A..11M"),
}


def minimum_period(mass, radius):
    c = tls_constants
    return 2*math.pi*math.sqrt((3*radius*c.R_sun)**3/(c.G*mass*c.M_sun))/c.SECONDS_PER_DAY


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("data", type=Path)
    opt = parser.parse_args()
    if version("transitleastsquares") != "2.0":
        parser.error("Use pinned TLS 2.0")
    with (HERE/"reference-tls-wotan-results.tsv").open() as f:
        bounds = {r["tic"]:(float(r["local_low_d"]),float(r["local_high_d"])) for r in csv.DictReader(f,delimiter="\t")
                  if r["tic"] in STELLAR and r["method"]=="TLS" and r["discovery_arm"]=="RAW"}
    with (HERE/"kotlin-coherent-control-products.tsv").open() as f:
        products = [r for r in csv.DictReader(f,delimiter="\t")
                    if r["tic"] in STELLAR and r["role"] in ("DISCOVERY_1","DISCOVERY_2")]
    print("tic\tname\tmodel\tmass_Msun\tradius_Rsun\tspan_days\twindow_low_d\twindow_high_d"
          "\tphysical_floor_d\tgrid_count\tgrid_low_d\tgrid_high_d\tNASA_bibcode")
    for tic,(name,m,r,cite) in STELLAR.items():
        a,b = [p for p in products if p["tic"]==tic]
        assert a["role"]=="DISCOVERY_1" and b["role"]=="DISCOVERY_2"
        ta=base.read_lc(opt.data,a)[0]
        tb=base.read_lc(opt.data,b)[0]
        assert ta[-1]<tb[0]
        span=float(tb[-1]-ta[0])
        lo,hi=bounds[tic]
        for label,mass,radius,ref in (("SOLAR",1.,1.,"NA"),("NASA_PSCOMPPARS",m,r,cite),("NASA_RAW_GRID_INTROSPECTION",m,r,cite)):
            with warnings.catch_warnings():
                warnings.simplefilter("ignore", UserWarning)
                try:
                    g=period_grid(radius,mass,span,period_min=lo,period_max=hi,
                                  n_transits_min=3,oversampling_factor=3,
                                  _is_fallback=label=="NASA_RAW_GRID_INTROSPECTION")
                except ValueError as exc:
                    if "Empty period grid." not in str(exc):
                        raise
                    g=[]
            print(tic,name,label,mass,radius,span,lo,hi,minimum_period(mass,radius),len(g),
                  min(g,default="NA"),max(g,default="NA"),ref,sep="\t")


if __name__=="__main__":
    main()
