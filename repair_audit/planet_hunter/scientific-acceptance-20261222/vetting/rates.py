import csv,math
from scipy.stats import beta
# These counts are descriptive numerical morphology/repeat outcomes, NOT
# actual promoted false positives. Source receipts selected cohort separately.
rows=[
('cross-trend','baseline/combined numeric',1,8,'cross-trend-review-20261222/summary.tsv'),
('secondary-physics','current numeric',0,8,'secondary-physics-20261222/REPORT.md'),
('third development','third-alias postfilter',0,6,'third-paired/README.md'),
('fourth holdout','third-alias postfilter',1,6,'third-paired/README.md'),
('fresh Astropy','current Kotlin morphology + third-alias',2,6,'independent-astropy-grid-20261222/REPORT.md'),
('fresh Astropy','full upstream grid morphology + third-alias; not production',1,6,'independent-astropy-grid-20261222/REPORT.md'),
]
with open('negative-rate-illustration.tsv','w') as f:
 w=csv.writer(f,delimiter='\t');w.writerow(['sample','method','numericalEBpasses','distinctEBs','oneSidedExact95UpperIfIID','evidence'])
 for name,method,k,n,src in rows:
  up=beta.ppf(.95,k+1,n-k) if k<n else 1.
  w.writerow([name,method,k,n,up,src])
print('Minimum n with zero failures for one-sided 95% upper <=0.05:',math.ceil(math.log(.05)/math.log(.95)))
