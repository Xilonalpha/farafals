# Conditional overlap of public historical TCE labels

Using the previously defined 3,249 distinct-TIC fixed pairs, selected by lexicographic first early/late sector pair among count-reconciled historical denominators without TCE outcomes, the observed contingency table is 167 both listed, 104 early only, 50 late only and 2,928 neither listed. No protected data or new requests were used.

Within each predeclared covariate group with n sources, a early and b late positive labels, a uniformly shuffled late assignment gives expected overlap ab/n. This is a hypothetical descriptive reference, not a validated exchangeability model. The exact rational expected overlap was calculated independently of the observed matching, and group membership/cell counts were reproduced in SQLite. The Mantel-Haenszel summary odds ratio is reported descriptively, not as a common causal effect.

| Conditioning | Groups | Hosts in groups with both varying margins | Hypothetical expected overlap | Observed/expected | Forced minimum overlap |
|---|---:|---:|---:|---:|---:|
| None | 1 | 3,249 | 18.1000 | 9.2265 | 0 |
| Sector pair | 6 | 3,249 | 18.9405 | 8.8171 | 0 |
| Sector pair + both CDPP bins | 66 | 2,934 | 34.5850 | 4.8287 | 2 |
| Above + Tmag | 182 | 2,506 | 44.4199 | 3.7596 | 6 |
| Above + planned detector pair | 688 | 1,497 | 69.1262 | 2.4159 | 26 |

The finest stratification has 290 singleton groups and 26 forced matches; it is sparse and not a preferred model. No stratification was chosen based on its result. The observed-over-expected ratio remains greater than one at every predeclared level, but attenuation with finer stratification and reduced informative sample size are substantial. The same TIC's astrophysics is persistent, and common observation/systematic effects, selection, and catalog uncertainty cannot be separated by these tabular comparisons. In particular these numbers do not estimate inter-target dependence, do not prove the absence of independent nulls in the frame, and are not an estimate of Hunter false alarms.

The independence criterion must be assessed at the whole terminal Hunter endpoint, on controls with verified observational and source identity, not inferred from historical no-TCE labels or nominal detector grouping. These data support caution against multiplying marginal single-sector detection probabilities as though the two labels were independent. No threshold or production changes, no certified null controls, no FAP/FPP/NFPP values. The previous frame remains frozen.

The computation uses exact rational group expectations, independently verified SQL contingency counts, and a byte-identical complete rerun. Technical statistical context: [Mantel and Haenszel (1959)](https://doi.org/10.1093/jnci/22.4.719); source data [official TESS TCE tables](https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_tce.html) and [planned observations](https://tess.mit.edu/public/target_lists/).
