# Offline tail/astrometric sensitivity result — Dec25

Protocol fixed before arithmetic, including the metadata-only tmgaia2 clarification. Exact source archives already retrieved in previous work (no new provider queries): model ZIP SHA9cc9d2542cb44b5244c2041ef1073ddf56e5282828bd9c120fb603af89ab81ab (permanent original model commit6f66aa4), nominal receipt ZIP SHAab066239ca3403a5c297fe94c9166e195d9272e4b8677e42bcde3433027dfaaa (permanent geometry/result commit2aede600). Original public stars/ECSV at311c678 exact Git blobs documented previous audit. All22 candidate source aliases omitted, ordinal index only. No protected data or new original downloads.

Official MAST overview https://outerspace.stsci.edu/spaces/TESS/pages/14563420/2.0%2B-%2BData%2BProduct%2BOverview documents physical PRF center, 13x13 finite support grid and 44-column coordinate offset from FFI/TPF; https://spacetelescope.github.io/mast_notebooks/notebooks/TESS/interm_tess_prf_retrieve/interm_tess_prf_retrieve.html explicitly adds +44 for calibrated FFI/TESSCut example. Official SDP ICD RevF names LC/TPF physical RAWX/Y CCD column/row, but does not independently settle actual LC-to-model shift on these exact data. Saved exact LC APERTURE WCS: all PHYSICAL/RAWX/RAWY PIXEL, CRPIX=(1,1), unit CDELT; S20 CRVAL=(538,94), cam2/CCD1; S25=(1764,976), cam1/CCD1; S17=(746,29), cam3/CCD3. Prior full LC mask equals archived TPF mask. Hence +44 is document-supported hypothesis, not a silently assumed correction; both cases conditional and actual source/PRF registration still unverified. Under that shift S20 all11 sources and their target fall into unavailable model cell, no extrapolation/retrieval. Other 11 covered.

Official TIC v8 notes https://outerspace.stsci.edu/spaces/TESS/pages/40927681/TIC%2Bv8%2Band%2BCTL%2Bv8.xx%2BData%2BRelease%2BNotes explicitly warn ra/dec are propagated J2000, use original catalog RA_orig/Dec_orig+PM; tmgaia2 means Gaia DR2 source with unique 2MASS match. All25 archived rows version20190415 POSflag=tmgaia2. 24/25 PMflag=gaia2, one source hsoy and unavailable. Official Gaia DR2 catalogue https://gea.esac.esa.int/archive/documentation/GDR2/Gaia_archive/chap_datamodel/sec_dm_main_tables/ssec_dm_gaia_source.html defines alpha* errors/PM; https://gea.esac.esa.int/archive/documentation/GDR2/Catalogue_consolidation/chap_cu9gat/sec_cu9gat_intro/ confirms J2015.5 all ref_epoch. Nominal linear tangent motion from original coordinates (not double PM of J2000), declared sector midpoint interpreted approximate Julian years; no absolute TDB→TCB conversion, parallax, perspective, pointing or astronomical identity. Formal upper bound on linear marginal SD (not covariance/physical confidence) uses Cauchy and tangent Jacobian. Official Gaia transforms/correlation: https://gea.esac.esa.int/archive/documentation/GDR3/Data_processing/chap_cu3ast/sec_cu3ast_intro/ssec_cu3ast_intro_tansforms.html and https://gea.esac.esa.int/archive/documentation/GDR3/Data_processing/chap_cu3ast/sec_cu3ast_quality/ssec_cu3ast_quality_corr.html .

Independent raw FITS header audit (24 image HDUs): all BUNIT absent; 12 DATATYPE PRF,12 Uncertainties; ORIGIN MIT and DATE01-May-2019 all24; zero normalization, total flux, tail or encircled-energy header declarations. 972 sampled tabulated sums min0.9974042095179796 median1 max1.0000000000000013; outer border mass INSIDE stamp fraction min0.0046432713641031175 median0.007045187345501079 max0.010707244520127196. Near-unit numerical sum does not establish missing total flux. TESS Handbook https://archive.stsci.edu/files/live/sites/mast/files/home/missions-and-data/active-missions/tess/_documents/TESS_Instrument_Handbook_v0.1.pdf section7.6 and MAST overview quote interpolation/fit accuracy, not global tail mass or a rigorous uncertainty bound. Arbitrary unknown extra-stamp nonnegative tail distribution yields same tabulated relative sample data but different absolute aperture capture: nonidentifiable. Even where all aperture pixels inside stamp, total flux scale remains unknown. 

Fourteen of 22 nominal source-aligned stamp footprints leave some exact aperture pixels outside finite stamp. Conditional sufficient common lower bound on fraction of *total* source flux within stamp, sigma, to prove capacity<1 under this limited shape and worst-case extra-stamp tail allocation:
  K=nominal Tmag flux ratio/frozen corrected depth, q_i=upper neighbour finite-stamp capture, q_t=lower target finite-stamp capture. If all mask inside, sigma>K*q_i/q_t. Otherwise sigma>K/[q_t+K*(1-q_i)]. Derivation: A_t≥sigma*q_t, A_i≤q_i (inside) or 1−sigma*(1−q_i) (outside). Both unknown stamp fractions≥sigma is an assumed condition, not observed. Unknown total throughput and actual source position preclude using these thresholds as physical decisions. Maximum sigma requirement nominal .9778501020, illustrative error-box .9799388734; would need externally justified >97.9939% common capture under this conditional model, not measured here.

Actual numerical aggregate and per-sector results (all22 unresolved, no physical FPP/FAP/NFPP):
```json
{
  "overall": {
    "formal_sd_radial_pix": {
      "max": 0.00013193145846745774,
      "median": 0.000033328364854176856,
      "min": 0.000012939024868837337,
      "n": 21
    },
    "integer_center_changes": 0,
    "movement": {
      "max": 0.05402512312132401,
      "median": 0.007660931521894997,
      "min": 0.003233146679290303,
      "n": 21
    },
    "n": 22,
    "offset44": {
      "box": {
        "max": 0.1689878511836521,
        "median": 0.01625265353895804,
        "min": 0,
        "n": 11
      },
      "model_available": 11,
      "nominal": {
        "max": 0.12417140633678797,
        "median": 0.008131297118311927,
        "min": 0,
        "n": 11
      },
      "pair_available": 11
    },
    "pm_native": {
      "box": {
        "max": 0.3723230491028762,
        "median": 0.014434750460111483,
        "min": 0,
        "n": 21
      },
      "model_available": 21,
      "nominal": {
        "max": 0.3025850094514606,
        "median": 0.00758443486502388,
        "min": 0,
        "n": 21
      },
      "pair_available": 21
    },
    "pm_offset44": {
      "box": {
        "max": 0.16898727569783914,
        "median": 0.01625304851594906,
        "min": 0,
        "n": 11
      },
      "model_available": 11,
      "nominal": {
        "max": 0.12417097262209163,
        "median": 0.008131458496297908,
        "min": 0,
        "n": 11
      },
      "pair_available": 11
    },
    "sigma_box": {
      "max": 0.9799388733771192,
      "median": 0.7349011471826261,
      "min": 0.02784555436691138,
      "n": 22
    },
    "sigma_box_ge1": 0,
    "sigma_nominal": {
      "max": 0.9778501020423472,
      "median": 0.7253596854150044,
      "min": 0.02055458738527423,
      "n": 22
    },
    "sigma_nominal_ge1": 0,
    "tail_aperture_outside": 14
  },
  "sectors": [
    {
      "epoch_delta_years": 4.515513100282078,
      "formal_sd_radial_pix": {
        "max": 0.00013193145846745774,
        "median": 0.00006476736542921369,
        "min": 0.00001883677515243226,
        "n": 10
      },
      "integer_center_changes": 0,
      "movement": {
        "max": 0.03081694805120822,
        "median": 0.0062569695746242816,
        "min": 0.004558624080249283,
        "n": 10
      },
      "n": 11,
      "nominal_projection_max_abs_error_pix": 5.4569682106375694e-12,
      "offset44": {
        "box": null,
        "model_available": 0,
        "nominal": null,
        "pair_available": 0
      },
      "pm_native": {
        "box": {
          "max": 0.3723230491028762,
          "median": 0.006920422829583489,
          "min": 0,
          "n": 10
        },
        "model_available": 10,
        "nominal": {
          "max": 0.3025850094514606,
          "median": 0.003989218263603033,
          "min": 0,
          "n": 10
        },
        "pair_available": 10
      },
      "pm_offset44": {
        "box": null,
        "model_available": 0,
        "nominal": null,
        "pair_available": 0
      },
      "sector": 20,
      "sigma_box": {
        "max": 0.9799388733771192,
        "median": 0.7694814568296243,
        "min": 0.05563650700381461,
        "n": 11
      },
      "sigma_box_ge1": 0,
      "sigma_nominal": {
        "max": 0.9778501020423472,
        "median": 0.758699376607404,
        "min": 0.03791971878834419,
        "n": 11
      },
      "sigma_nominal_ge1": 0,
      "tail_aperture_outside": 8,
      "target_formal_sd_radial_pixels": 0.000022513092551291334,
      "target_movement_pixels": 0.2111913810342257
    },
    {
      "epoch_delta_years": 4.901028699623339,
      "formal_sd_radial_pix": {
        "max": 0.000057768387322829205,
        "median": 0.000021294052607503955,
        "min": 0.00001475021881801036,
        "n": 9
      },
      "integer_center_changes": 0,
      "movement": {
        "max": 0.044446549978421034,
        "median": 0.010944901574893277,
        "min": 0.003233146679290303,
        "n": 9
      },
      "n": 9,
      "nominal_projection_max_abs_error_pix": 7.048583938740194e-12,
      "offset44": {
        "box": {
          "max": 0.1689878511836521,
          "median": 0.01625265353895804,
          "min": 0,
          "n": 9
        },
        "model_available": 9,
        "nominal": {
          "max": 0.12417140633678797,
          "median": 0.008131297118311927,
          "min": 0,
          "n": 9
        },
        "pair_available": 9
      },
      "pm_native": {
        "box": {
          "max": 0.17131504671538025,
          "median": 0.015511129628813385,
          "min": 0,
          "n": 9
        },
        "model_available": 9,
        "nominal": {
          "max": 0.1265210356015567,
          "median": 0.007933197984567745,
          "min": 0,
          "n": 9
        },
        "pair_available": 9
      },
      "pm_offset44": {
        "box": {
          "max": 0.16898727569783914,
          "median": 0.01625304851594906,
          "min": 0,
          "n": 9
        },
        "model_available": 9,
        "nominal": {
          "max": 0.12417097262209163,
          "median": 0.008131458496297908,
          "min": 0,
          "n": 9
        },
        "pair_available": 9
      },
      "sector": 25,
      "sigma_box": {
        "max": 0.9493026767153161,
        "median": 0.6588366302132587,
        "min": 0.02784555436691138,
        "n": 9
      },
      "sigma_box_ge1": 0,
      "sigma_nominal": {
        "max": 0.9454109374352864,
        "median": 0.6424971614513245,
        "min": 0.02055458738527423,
        "n": 9
      },
      "sigma_nominal_ge1": 0,
      "tail_aperture_outside": 5,
      "target_formal_sd_radial_pixels": 0.000016649085228059195,
      "target_movement_pixels": 0.03878082881066868
    },
    {
      "epoch_delta_years": 4.3006355421225635,
      "formal_sd_radial_pix": {
        "max": 0.000013890361259937127,
        "median": 0.000013414693064387233,
        "min": 0.000012939024868837337,
        "n": 2
      },
      "integer_center_changes": 0,
      "movement": {
        "max": 0.05402512312132401,
        "median": 0.035630492911542015,
        "min": 0.017235862701760023,
        "n": 2
      },
      "n": 2,
      "nominal_projection_max_abs_error_pix": 2.0463630789890885e-12,
      "offset44": {
        "box": {
          "max": 0.05119580154832909,
          "median": 0.032798990793998034,
          "min": 0.014402180039666977,
          "n": 2
        },
        "model_available": 2,
        "nominal": {
          "max": 0.037263635057461074,
          "median": 0.022399053422964253,
          "min": 0.007534471788467429,
          "n": 2
        },
        "pair_available": 2
      },
      "pm_native": {
        "box": {
          "max": 0.05242407227738422,
          "median": 0.03342941136874785,
          "min": 0.014434750460111483,
          "n": 2
        },
        "model_available": 2,
        "nominal": {
          "max": 0.03847434790030181,
          "median": 0.023029391382662846,
          "min": 0.00758443486502388,
          "n": 2
        },
        "pair_available": 2
      },
      "pm_offset44": {
        "box": {
          "max": 0.05119540711252038,
          "median": 0.03279878698983714,
          "min": 0.014402166867153903,
          "n": 2
        },
        "model_available": 2,
        "nominal": {
          "max": 0.037263330057414876,
          "median": 0.02239890989175201,
          "min": 0.007534489726089148,
          "n": 2
        },
        "pair_available": 2
      },
      "sector": 17,
      "sigma_box": {
        "max": 0.936724293729848,
        "median": 0.49457438192264547,
        "min": 0.05242447011544298,
        "n": 2
      },
      "sigma_box_ge1": 0,
      "sigma_nominal": {
        "max": 0.9324629274020005,
        "median": 0.485468793080965,
        "min": 0.03847465875992953,
        "n": 2
      },
      "sigma_nominal_ge1": 0,
      "tail_aperture_outside": 1,
      "target_formal_sd_radial_pixels": 0.00001507246080899039,
      "target_movement_pixels": 0.01207222743284261
    }
  ]
}
```

Per-ordinal conditionals, no source alias or position retained here:
```json
[
  {
    "formal_sd_radial_pixels": 0.00009280847798776516,
    "integer_center_changes": false,
    "movement_pixels": 0.004993446628039588,
    "offset44_capacity": null,
    "offset44_model_available": false,
    "offset44_target_available": false,
    "ordinal": 1,
    "outside": false,
    "pm_native_capacity": {
      "box": 0.3723230491028762,
      "nominal": 0.3025850094514606
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": null,
    "pm_offset44_model_available": false,
    "pm_offset44_target_available": false,
    "sector": 20,
    "sigma_box": 0.38347770857744645,
    "sigma_nominal": 0.3098810758901869
  },
  {
    "formal_sd_radial_pixels": 0.00013193145846745774,
    "integer_center_changes": false,
    "movement_pixels": 0.007660931521894997,
    "offset44_capacity": null,
    "offset44_model_available": false,
    "offset44_target_available": false,
    "ordinal": 2,
    "outside": false,
    "pm_native_capacity": {
      "box": 0.32302610798564,
      "nominal": 0.2661523752299342
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": null,
    "pm_offset44_model_available": false,
    "pm_offset44_target_available": false,
    "sector": 20,
    "sigma_box": 0.3327037597530597,
    "sigma_nominal": 0.27256974699078657
  },
  {
    "formal_sd_radial_pixels": null,
    "integer_center_changes": null,
    "movement_pixels": null,
    "offset44_capacity": null,
    "offset44_model_available": false,
    "offset44_target_available": false,
    "ordinal": 3,
    "outside": false,
    "pm_native_capacity": null,
    "pm_native_model_available": false,
    "pm_native_target_available": true,
    "pm_offset44_capacity": null,
    "pm_offset44_model_available": false,
    "pm_offset44_target_available": false,
    "sector": 20,
    "sigma_box": 0.05563650700381461,
    "sigma_nominal": 0.03791971878834419
  },
  {
    "formal_sd_radial_pixels": 0.00008703808091433074,
    "integer_center_changes": false,
    "movement_pixels": 0.006262764916301785,
    "offset44_capacity": null,
    "offset44_model_available": false,
    "offset44_target_available": false,
    "ordinal": 4,
    "outside": true,
    "pm_native_capacity": {
      "box": 0.045784596372939475,
      "nominal": 0.03269715905622702
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": null,
    "pm_offset44_model_available": false,
    "pm_offset44_target_available": false,
    "sector": 20,
    "sigma_box": 0.7694814568296243,
    "sigma_nominal": 0.758699376607404
  },
  {
    "formal_sd_radial_pixels": 0.00008069313555452138,
    "integer_center_changes": false,
    "movement_pixels": 0.006057654418657576,
    "offset44_capacity": null,
    "offset44_model_available": false,
    "offset44_target_available": false,
    "ordinal": 5,
    "outside": true,
    "pm_native_capacity": {
      "box": 0.009522972241629105,
      "nominal": 0.0054050127168221015
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": null,
    "pm_offset44_model_available": false,
    "pm_offset44_target_available": false,
    "sector": 20,
    "sigma_box": 0.7460739892731342,
    "sigma_nominal": 0.7365081210769351
  },
  {
    "formal_sd_radial_pixels": 0.00001883677515243226,
    "integer_center_changes": false,
    "movement_pixels": 0.005504932262754353,
    "offset44_capacity": null,
    "offset44_model_available": false,
    "offset44_target_available": false,
    "ordinal": 6,
    "outside": true,
    "pm_native_capacity": {
      "box": 0.12186777191303068,
      "nominal": 0.07373862957668405
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": null,
    "pm_offset44_model_available": false,
    "pm_offset44_target_available": false,
    "sector": 20,
    "sigma_box": 0.9799388733771192,
    "sigma_nominal": 0.9778501020423472
  },
  {
    "formal_sd_radial_pixels": 0.0000297417310773736,
    "integer_center_changes": false,
    "movement_pixels": 0.03081694805120822,
    "offset44_capacity": null,
    "offset44_model_available": false,
    "offset44_target_available": false,
    "ordinal": 7,
    "outside": true,
    "pm_native_capacity": {
      "box": 0,
      "nominal": 0
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": null,
    "pm_offset44_model_available": false,
    "pm_offset44_target_available": false,
    "sector": 20,
    "sigma_box": 0.9356263044754298,
    "sigma_nominal": 0.9328260315319675
  },
  {
    "formal_sd_radial_pixels": 0.00003449711317599039,
    "integer_center_changes": false,
    "movement_pixels": 0.006251174232946777,
    "offset44_capacity": null,
    "offset44_model_available": false,
    "offset44_target_available": false,
    "ordinal": 8,
    "outside": true,
    "pm_native_capacity": {
      "box": 0.004317873417537872,
      "nominal": 0.002573423810383965
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": null,
    "pm_offset44_model_available": false,
    "pm_offset44_target_available": false,
    "sector": 20,
    "sigma_box": 0.9148579733135674,
    "sigma_nominal": 0.911092809221302
  },
  {
    "formal_sd_radial_pixels": 0.000048841595303906,
    "integer_center_changes": false,
    "movement_pixels": 0.024581564147835504,
    "offset44_capacity": null,
    "offset44_model_available": false,
    "offset44_target_available": false,
    "ordinal": 9,
    "outside": true,
    "pm_native_capacity": {
      "box": 0,
      "nominal": 0
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": null,
    "pm_offset44_model_available": false,
    "pm_offset44_target_available": false,
    "sector": 20,
    "sigma_box": 0.9548298030156113,
    "sigma_nominal": 0.9528227660313798
  },
  {
    "formal_sd_radial_pixels": 0.00008245606474355028,
    "integer_center_changes": false,
    "movement_pixels": 0.004558624080249283,
    "offset44_capacity": null,
    "offset44_model_available": false,
    "offset44_target_available": false,
    "ordinal": 10,
    "outside": true,
    "pm_native_capacity": {
      "box": 0.003671030823536702,
      "nominal": 0.0022051989428710276
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": null,
    "pm_offset44_model_available": false,
    "pm_offset44_target_available": false,
    "sector": 20,
    "sigma_box": 0.7237283050921182,
    "sigma_nominal": 0.7142112497530738
  },
  {
    "formal_sd_radial_pixels": 0.0000469881137975877,
    "integer_center_changes": false,
    "movement_pixels": 0.00691718002182056,
    "offset44_capacity": null,
    "offset44_model_available": false,
    "offset44_target_available": false,
    "ordinal": 11,
    "outside": true,
    "pm_native_capacity": {
      "box": 0,
      "nominal": 0
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": null,
    "pm_offset44_model_available": false,
    "pm_offset44_target_available": false,
    "sector": 20,
    "sigma_box": 0.8642538985836777,
    "sigma_nominal": 0.8588173976752709
  },
  {
    "formal_sd_radial_pixels": 0.000025766540395428957,
    "integer_center_changes": false,
    "movement_pixels": 0.003233146679290303,
    "offset44_capacity": {
      "box": 0.1689878511836521,
      "nominal": 0.12417140633678797
    },
    "offset44_model_available": true,
    "offset44_target_available": true,
    "ordinal": 1,
    "outside": false,
    "pm_native_capacity": {
      "box": 0.17131504671538025,
      "nominal": 0.1265210356015567
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": {
      "box": 0.16898727569783914,
      "nominal": 0.12417097262209163
    },
    "pm_offset44_model_available": true,
    "pm_offset44_target_available": true,
    "sector": 25,
    "sigma_box": 0.17131561896762898,
    "sigma_nominal": 0.12652146334618639
  },
  {
    "formal_sd_radial_pixels": 0.000033328364854176856,
    "integer_center_changes": false,
    "movement_pixels": 0.011158831487676742,
    "offset44_capacity": {
      "box": 0.028275424862158987,
      "nominal": 0.02072770852495805
    },
    "offset44_model_available": true,
    "offset44_target_available": true,
    "ordinal": 2,
    "outside": false,
    "pm_native_capacity": {
      "box": 0.027845528244451394,
      "nominal": 0.02055460589784529
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": {
      "box": 0.028275396550062965,
      "nominal": 0.020727723435717525
    },
    "pm_offset44_model_available": true,
    "pm_offset44_target_available": true,
    "sector": 25,
    "sigma_box": 0.02784555436691138,
    "sigma_nominal": 0.02055458738527423
  },
  {
    "formal_sd_radial_pixels": 0.000021294052607503955,
    "integer_center_changes": false,
    "movement_pixels": 0.010870226165720575,
    "offset44_capacity": {
      "box": 0.03678811932726137,
      "nominal": 0.02596521382658071
    },
    "offset44_model_available": true,
    "offset44_target_available": true,
    "ordinal": 3,
    "outside": false,
    "pm_native_capacity": {
      "box": 0.03615580374583528,
      "nominal": 0.025698240845436485
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": {
      "box": 0.036788236099425595,
      "nominal": 0.02596533252220332
    },
    "pm_offset44_model_available": true,
    "pm_offset44_target_available": true,
    "sector": 25,
    "sigma_box": 0.03615569117198858,
    "sigma_nominal": 0.025698121919654534
  },
  {
    "formal_sd_radial_pixels": 0.000057768387322829205,
    "integer_center_changes": false,
    "movement_pixels": 0.044446549978421034,
    "offset44_capacity": {
      "box": 0.003251768950127388,
      "nominal": 0.0017196012078589773
    },
    "offset44_model_available": true,
    "offset44_target_available": true,
    "ordinal": 4,
    "outside": true,
    "pm_native_capacity": {
      "box": 0.003183303811217492,
      "nominal": 0.00169292391677885
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": {
      "box": 0.0032518184714977485,
      "nominal": 0.00171960956723543
    },
    "pm_offset44_model_available": true,
    "pm_offset44_target_available": true,
    "sector": 25,
    "sigma_box": 0.6588366302132587,
    "sigma_nominal": 0.6424971614513245
  },
  {
    "formal_sd_radial_pixels": 0.000017191962816107652,
    "integer_center_changes": false,
    "movement_pixels": 0.027439101670955927,
    "offset44_capacity": {
      "box": 0.01625265353895804,
      "nominal": 0.008131297118311927
    },
    "offset44_model_available": true,
    "offset44_target_available": true,
    "ordinal": 5,
    "outside": true,
    "pm_native_capacity": {
      "box": 0.015511129628813385,
      "nominal": 0.007933197984567745
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": {
      "box": 0.01625304851594906,
      "nominal": 0.008131458496297908
    },
    "pm_offset44_model_available": true,
    "pm_offset44_target_available": true,
    "sector": 25,
    "sigma_box": 0.9493026767153161,
    "sigma_nominal": 0.9454109374352864
  },
  {
    "formal_sd_radial_pixels": 0.00001475021881801036,
    "integer_center_changes": false,
    "movement_pixels": 0.010944901574893277,
    "offset44_capacity": {
      "box": 0.054567011174692044,
      "nominal": 0.0363605241743407
    },
    "offset44_model_available": true,
    "offset44_target_available": true,
    "ordinal": 6,
    "outside": false,
    "pm_native_capacity": {
      "box": 0.05381179355634854,
      "nominal": 0.03602762735117885
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": {
      "box": 0.05456651480251941,
      "nominal": 0.036360229105470536
    },
    "pm_offset44_model_available": true,
    "pm_offset44_target_available": true,
    "sector": 25,
    "sigma_box": 0.053812281875994336,
    "sigma_nominal": 0.03602791808731956
  },
  {
    "formal_sd_radial_pixels": 0.000033495459095702755,
    "integer_center_changes": false,
    "movement_pixels": 0.0058770491434255515,
    "offset44_capacity": {
      "box": 0.0012377877530749233,
      "nominal": 0.0007008766272843821
    },
    "offset44_model_available": true,
    "offset44_target_available": true,
    "ordinal": 7,
    "outside": true,
    "pm_native_capacity": {
      "box": 0.0012113723745030519,
      "nominal": 0.000694479656677967
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": {
      "box": 0.0012377867893738053,
      "nominal": 0.0007008763334457713
    },
    "pm_offset44_model_available": true,
    "pm_offset44_target_available": true,
    "sector": 25,
    "sigma_box": 0.7078603484094961,
    "sigma_nominal": 0.6929817402736861
  },
  {
    "formal_sd_radial_pixels": 0.000019316595738418275,
    "integer_center_changes": false,
    "movement_pixels": 0.013554159204181768,
    "offset44_capacity": {
      "box": 0.0066663130306264555,
      "nominal": 0.003862745184102143
    },
    "offset44_model_available": true,
    "offset44_target_available": true,
    "ordinal": 8,
    "outside": true,
    "pm_native_capacity": {
      "box": 0.0065888743517408315,
      "nominal": 0.003845215208783964
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": {
      "box": 0.006666312222842955,
      "nominal": 0.003862738465416468
    },
    "pm_offset44_model_available": true,
    "pm_offset44_target_available": true,
    "sector": 25,
    "sigma_box": 0.87034486436537,
    "sigma_nominal": 0.8618632282163488
  },
  {
    "formal_sd_radial_pixels": 0.000020802002881931776,
    "integer_center_changes": false,
    "movement_pixels": 0.0073644769795032814,
    "offset44_capacity": {
      "box": 0,
      "nominal": 0
    },
    "offset44_model_available": true,
    "offset44_target_available": true,
    "ordinal": 9,
    "outside": true,
    "pm_native_capacity": {
      "box": 0,
      "nominal": 0
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": {
      "box": 0,
      "nominal": 0
    },
    "pm_offset44_model_available": true,
    "pm_offset44_target_available": true,
    "sector": 25,
    "sigma_box": 0.8501945393334515,
    "sigma_nominal": 0.8410052343857831
  },
  {
    "formal_sd_radial_pixels": 0.000012939024868837337,
    "integer_center_changes": false,
    "movement_pixels": 0.017235862701760023,
    "offset44_capacity": {
      "box": 0.05119580154832909,
      "nominal": 0.037263635057461074
    },
    "offset44_model_available": true,
    "offset44_target_available": true,
    "ordinal": 1,
    "outside": false,
    "pm_native_capacity": {
      "box": 0.05242407227738422,
      "nominal": 0.03847434790030181
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": {
      "box": 0.05119540711252038,
      "nominal": 0.037263330057414876
    },
    "pm_offset44_model_available": true,
    "pm_offset44_target_available": true,
    "sector": 17,
    "sigma_box": 0.05242447011544298,
    "sigma_nominal": 0.03847465875992953
  },
  {
    "formal_sd_radial_pixels": 0.000013890361259937127,
    "integer_center_changes": false,
    "movement_pixels": 0.05402512312132401,
    "offset44_capacity": {
      "box": 0.014402180039666977,
      "nominal": 0.007534471788467429
    },
    "offset44_model_available": true,
    "offset44_target_available": true,
    "ordinal": 2,
    "outside": true,
    "pm_native_capacity": {
      "box": 0.014434750460111483,
      "nominal": 0.00758443486502388
    },
    "pm_native_model_available": true,
    "pm_native_target_available": true,
    "pm_offset44_capacity": {
      "box": 0.014402166867153903,
      "nominal": 0.007534489726089148
    },
    "pm_offset44_model_available": true,
    "pm_offset44_target_available": true,
    "sector": 17,
    "sigma_box": 0.936724293729848,
    "sigma_nominal": 0.9324629274020005
  }
]
```

Independent TAN forward+inverse matrix reproduces original saved nominal WCS raw coordinates at maximum absolute discrepancy 7.05e-12 pixel; numerical Jacobian finite differences at 1 and2 mas agree within prereg 1e-8 pixel/mas sanity, no WCS accuracy claim. 21/22 nominal eligible neighbour PM shifts [0.003233,0.054025]px, median0.007661, reported linear SD upper radial [1.29e-5,1.319e-4]px; target S20 shift0.211191px. No neighbor integer center changes. Actual source/target uncertainty dominated by unverified identity/missing full covariance and uncalibrated WCS/pointing/tails, not this formal marginal projection. +44 conditional capacity pairs 11/22; native PM 21/22; PM+44 11/22. No new source or model data. Results above do not exclude any source. Finite next prerequisite: authoritative actual LC-to-PRF calibration registration, complete exact model cells for the doc-supported offset; full source identities/epoch covariance and original detector pointing/TPF evidence; external calibrated encircled energy/tail and saturation/ghost bounds. No probability enabled. No ref mutations.

Reproduction: `python3 reproduce.py` from a local Git clone with the two exact custody commits and NumPy. The repository input adapter has not been separately executed; the same numerical code was executed against the prior exact ZIP bytes and the original output is reported here. The embedded ordinal metadata is only the frozen public fixture input, with original stars/ECSV Git blob commitments and no source identifiers or protected data. No provider requests occur. The adapter opens immutable Git objects, and checks prior model custody manifest and each original model hash. The existing six nominal JSON receipts remain in their exact permanent commit.
