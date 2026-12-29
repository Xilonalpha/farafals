# Registru cumulativ al auditului științific SINTESYS

Baza lotului de preluare extinsă este `19f37e75b24170881603b6a78169920c5718262e`, pe `integration-rc123`. Documentul cumulativ actual are 110.600 octeți și 936 linii, SHA-256 `dbb0ddc62c3fa9cee4ba0bb52d691984d590bae58f0d99c9487cdf72a33ce0e3`. Documentul combină mai multe commituri istorice; numărătoarea și pasajele sale nu sunt verdictul ramurii curente.

[Registrul TSV](science-audit.tsv) menține 1.276 de identificatori consecutivi: 567 descriși doar în grup și 709 individual. Primele 523 de rânduri preexistente au fost preluate cu starea lor; [descrierile grupate](grouped-intake.md) nu inventează asocierea subpunct–identificator. [Inventarul Kotlin](kotlin-inventory.tsv) fixează toate cele **655** fișiere `.kt` urmărite în lot, inclusiv 13 adăugate peste cele **642** ale bazei (346 producție Android, 159 teste JVM, 12 instrumentare, 125 alte trasee la bază), cu digest Git individual. **Inventariat nu înseamnă auditat.** Baza veche `853451d` conținea 624 fișiere; procentele raportate acolo nu se transferă asupra bazei noi.

- `PENDING_RECONCILIATION`: constatare preluată, fără verdict nou.
- `VERIFIED_CORRECTION` / `VERIFIED_PROTECTION`: corecție sau protecție verificată; testul, rezultatul, calea și limitele de verificare sunt obligatorii.
- `PARTIALLY_VERIFIED`: există verificări efective, dar o parte din cerință rămâne.
- `NEEDS_EXPERIMENT` / `EXTERNAL_BLOCKER`: niciuna nu echivalează cu remediere.

`PATCH_IN_THIS_CHANGE` desemnează commitul care introduce rândul și fișierele în aceeași modificare; se rezolvă fără autoreferință folosind `git log -1 -S '<eticheta distinctă a rezultatului>' -- repair_audit/audit_registry/science-audit.tsv`. Linkurile de commit și starea exactă CI sunt transmise separat. `python3 repair_audit/audit_registry/verify-registry.py` verifică univocitatea și schema, nu validitatea științifică a celor 1.276 de poziții.

## Referințe primare pentru prioritățile lotului

- [AAVSO: formatul raportului de tranzit](https://archive.aavso.org/aavso-exoplanet-report-file-format/) și [NASA Exoplanet Watch: transmiterea fotometriei](https://science.nasa.gov/citizen-science/exoplanet-watch/how-to-contribute/how-to-submit-your-data/). Formatul nu certifică observatorul, originea sau reducerea datelor.
- [NASA/TESS Science Data Products Description](https://ntrs.nasa.gov/citations/20205008729): metadatele DV sunt asociate evenimentului, nu unui TIC sau unei valori de perioadă luate separat.
- [CDS HiPS2FITS](https://alasky.cds.unistra.fr/hips-image-services/hips2fits) și [Android: decodare cu verificarea prealabilă a dimensiunii](https://developer.android.com/topic/performance/graphics/load-bitmap): JPEG este produs vizual; nu este o măsurătoare fotometrică sau o soluție WCS.
- [Holczer et al. (2016), sursa publicată Kepler-9 b](https://doi.org/10.3847/0067-0049/225/1/9): incertitudinile observate la timpi sunt diferite de covarianța ajustării unei efemeride liniare. Niciuna nu justifică o eroare predictivă fără un model adecvat reziduurilor.

Lot temporal ulterior: [corecții, surse și limite](lot-temporal-evidence.md).
Inventarul poate fi regenerat din index cu `python3 repair_audit/audit_registry/inventory-kotlin.py --staged`.

Lot pe subsisteme: [corecții, surse și limite](lot-subsystems.md).

Lot Hunter: [FITS, ephemeride și exporturi](lot-hunter-evidence.md).

Reconciliere exactă: [recensământ, probe și testele pe telefon](lot-census-2026-12-21.md).

Lot 2026-12-22: [dovezi pe grupuri SCI-201–234, schema Gaia, actualitatea paginilor și ESO UWS](../planet_hunter/established-methods-20261222/REPORT.md). Trei remedieri testate pe sursele Kotlin reale; nu se atribuie arbitrar identificatori individuali celor descriși grupat. Verificarea integrală a celor 1.276 rămâne deschisă.
