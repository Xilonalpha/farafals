"""Independent partitioned log-domain arithmetic on captured exact original lnZ vectors. Not a new posterior/calibration."""
import csv,math,glob,decimal,os
D=decimal.Decimal
def lse(x):
 m=max(x,default=-math.inf)
 return m+math.log(math.fsum(math.exp(v-m) for v in x if math.isfinite(v))) if math.isfinite(m) else -math.inf
def softplus(x):
 if x==math.inf:return x
 if x==-math.inf:return 0.
 return max(0.,x)+math.log1p(math.exp(-abs(x)))
def logs(z):
 if any(math.isnan(x) or x==math.inf for x in z) or not any(math.isfinite(x) for x in z):raise ValueError('invalid scenario evidence')
 m=max(z);z=[v-m for v in z];lf=lse([v for i,v in enumerate(z) if i not in (0,3,9)]);lp=lse([z[i] for i in (0,3,9)]);return -softplus(lp-lf),-softplus(lf-lp)
print('tic\tN\tseed\tlogFPP_partitioned\tlogPlanet_partitioned\tlogFPP_decimal\tlogPlanet_decimal\tabs_max_log_difference\tstatus')
for p in sorted(glob.glob('*/scenarios-*.csv')):
 tic=os.path.basename(os.path.dirname(p));_,n,seed=os.path.basename(p).removesuffix('.csv').split('-'); rows=list(csv.DictReader(open(p)));assert [rows[i]['scenario'] for i in (0,3,9)]==['TP','PTP','DTP'];z=[float(r['lnZ']) for r in rows];lf,lp=logs(z)
 with decimal.localcontext() as c:
  c.prec=80;c.Emin=-999999999;c.Emax=999999999
  a=[D(str(v)) for v in z];m=max(a);w=[(v-m).exp() for v in a];f=sum(v for i,v in enumerate(w) if i not in (0,3,9));p=sum(w[i] for i in (0,3,9));total=f+p;df=(f/total).ln();dp=(p/total).ln()
 d=max(abs(lf-float(df)),abs(lp-float(dp)));assert d<1e-7,(tic,n,seed,d)
 print(tic,n,seed,lf,lp,str(df),str(dp),d,'NUMERIC_ARITHMETIC_ONLY',sep='\t')
