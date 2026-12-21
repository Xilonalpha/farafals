# Registru cumulativ al auditului științific SINTESYS

Bază versionată: `853451dfb58948f6322151c441b9a174157db9a9`, ramura `integration-rc123`. Documentul independent primit pe 21 decembrie 2026 a fost citit integral (312 linii). Versiunile istorice menționate în document nu sunt confundate cu această bază.

[Registrul TSV](science-audit.tsv) înregistrează SCI-001–523, fără a interpreta acest număr drept totalul defectelor active. Pentru 305 poziții sursa oferă doar o descriere de grup; [descrierile păstrate](grouped-intake.md) nu inventează asocierea detaliu–identificator. Alte 218 poziții au descriere individuală. Reconcilierea pe fișiere a găsit exact **624 fișiere Kotlin urmărite în baza Git**, dintre care **342 sub `app/src/main`**. Cele **250** de fișiere inspectate (40,06%) sunt numărul raportat de auditorul sursă, nu o afirmație că acest lot a reverificat 250 sau a închis auditul.

- `PENDING_RECONCILIATION`: constatare preluată, fără verdict nou.
- `VERIFIED_CORRECTION` / `VERIFIED_PROTECTION`: corecție sau protecție verificată; testul, rezultatul, calea și limitele de verificare sunt obligatorii.
- `PARTIALLY_VERIFIED`: există verificări efective, dar o parte din cerință rămâne.
- `NEEDS_EXPERIMENT` / `EXTERNAL_BLOCKER`: niciuna nu echivalează cu remediere.

`PATCH_IN_THIS_CHANGE` desemnează commitul care introduce rândul și fișierele în aceeași modificare; se rezolvă fără autoreferință folosind `git log -1 -S '<eticheta distinctă a rezultatului>' -- repair_audit/audit_registry/science-audit.tsv`. Linkurile de commit și starea exactă CI sunt transmise separat. `python3 repair_audit/audit_registry/verify-registry.py` verifică univocitatea și schema, nu validitatea științifică a celor 523 de poziții.

## Referințe primare pentru prioritățile lotului

- [AAVSO: formatul raportului de tranzit](https://archive.aavso.org/aavso-exoplanet-report-file-format/) și [NASA Exoplanet Watch: transmiterea fotometriei](https://science.nasa.gov/citizen-science/exoplanet-watch/how-to-contribute/how-to-submit-your-data/). Formatul nu certifică observatorul, originea sau reducerea datelor.
- [NASA/TESS Science Data Products Description](https://ntrs.nasa.gov/citations/20205008729): metadatele DV sunt asociate evenimentului, nu unui TIC sau unei valori de perioadă luate separat.
- [CDS HiPS2FITS](https://alasky.cds.unistra.fr/hips-image-services/hips2fits) și [Android: decodare cu verificarea prealabilă a dimensiunii](https://developer.android.com/topic/performance/graphics/load-bitmap): JPEG este produs vizual; nu este o măsurătoare fotometrică sau o soluție WCS.
- [Holczer et al. (2016), sursa publicată Kepler-9 b](https://doi.org/10.3847/0067-0049/225/1/9): incertitudinile observate la timpi sunt diferite de covarianța ajustării unei efemeride liniare. Niciuna nu justifică o eroare predictivă fără un model adecvat reziduurilor.
