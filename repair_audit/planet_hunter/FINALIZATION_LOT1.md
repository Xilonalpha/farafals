# Lot cumulativ 1: detecție, reluare, proveniență și separarea FAP

Baza inspectată este `0d12fc2`, exclusiv `integration-rc123`. Acest lot
nu certifică întregul audit, o nouă exoplanetă, emiterea unei alerte, o
calibrare FAP locală sau pregătirea pentru publicare.

## Corecții executabile și dovezi

| Cauza fundamentală | Traseu și corecție | Dovadă și limită |
|---|---|---|
| O singură regiune supraeșantionată putea ocupa toate cele 12 celule folosite pentru revizuire. | `TessFitsLightCurveEngine.fullSpectrumShadowTrials` selectează din grila calculată completă până la trei regiuni separate cu rezoluția aproximativă (1/T_A), folosind cel mult trei citiri suplimentare, fără a materializa un al doilea spectru. Ordinea este numai din A. Primele 12 celule rămân pentru afișare. | `FixedBlsShadowTest.completeSpectrumFindsDifferentRegionsHiddenFromTheTwelveDisplayCells` reproduce pierderea; `HunterBlsCheckpointTest.fileSpectrumMatchesUninterruptedBlsOnRealFits` compară lista de regiuni în memoria JVM și grila reluată de pe disc. Nu sunt testate toate regiunile posibile, iar criteriul de separare poate grupa două semnale foarte apropiate. |
| O felie de timp expirată putea sări peste refituri și totuși avansa TIC-ul. | `HunterSurveyRunner.unvalidatedAlternatives` nu mai întoarce rezultat terminal pe o listă parțială; `HunterAlternativeCheckpoint` comite fiecare rang verificat într-o fișă atomică cu hash, inclusiv «fără casetă estimabilă». Identitatea leagă raportul de grila exactă, rolurile FITS, pas, motiv și ordinea perioadelor. O grilă neevaluată apare distinct de o detecție negativă. | `HunterAlternativeCheckpointTest`: întrerupere înainte de primul rang, în timpul refitului, după un rang, verificarea reluării exacte, modificarea produsului sau a ordinii, corupere. Ultimul cursor nu este avansat pe calea `PendingGrid`. Nu certifică rezistența la întreruperea alimentării pe orice dispozitiv sau reluarea în interiorul unui singur refit. |
| Domeniul standard de la 0,6 zile nu putea vedea perioada adevărată a unor planete cu tranzit foarte scurt. | `HunterSurveyRunner.scanWindow` folosește infrastructura BLS incrementală și pentru banda 0,35–0,6 zile, în primul pas al campaniilor native fără evenimente înregistrate și cu gazde cunoscute. Fișa este separată; nu alimentează promovarea, notificarea, masca sau FAP. `HunterDiscoveryCampaign.checkpoint` separă noul domeniu de căutare de cursorul vechi; istoricul semnalelor rămâne separat și nu se șterge. | LHS 3844 b pe FITS reale S101→S102: banda veche dă aliasul aproape dublu de **0,92590 d**, cu 23 lovituri de control; banda nouă găsește orbește **0,462934 d**, SDE **12,7435**, **45/46** ferestre susținute și **0** lovituri de control. Lipsește o repetare, deci nu se promovează. Nicio dovadă pentru sub 0,35 d în producție, treceri reziduale în banda scurtă sau eficacitate generală. |
| Proveniența arhivei era dedusă din «servit local», un indicator comun pentru incluse și cache. | `ExoplanetCatalogRepository.offlineReference` marchează explicit populația inclusă; `RechartsDashboardHtmlBuilder.archiveOrigin` și `ExoplanetScreen` folosesc același clasificator și aceleași etichete în cele patru limbi. Importul NASA salvat, importul din sesiunea curentă și proveniența neconfirmată nu mai sunt amestecate în contoarele paginii. | `ArchivePresentationTest` exercită cele patru origini și cache vechi fără dată. Acest test nu dovedește afișarea la toate fonturile, limbile și plierile UI reale. |
| Testul instituțional compara importul Kotlin, dar nu verifica independent ce ajunge în JSON. | `.github/workflows/research-spoc-dvr-bootstrap.yml` rulează și scriitorul Kotlin de dovadă, apoi `verify-spoc-export.py` compară cu XML original și impune schema exclusiv arhivistică. | Două produse MAST pentru TIC 307210830: TCE 1 S12 și TCE 2 S1–13; hash, efemeridă, identitate și semnificație exactă. Controlul zero rămâne indisponibil și câmpul local introdus artificial este respins. Nu transferă probabilitatea NASA la BLS. |

Repere de cod în acest lot: `TessFitsLightCurveEngine.kt:1463–1500` și
`:1775–1777` (regiuni complete), `HunterSurveyRunner.kt:523–743`
(grile, bandă scurtă și reluare alternative), `HunterAlternativeCheckpoint.kt:46–111`
(fişe atomice), `ExoplanetCatalogRepository.kt:326` (origine explicită),
`RechartsDashboardHtmlBuilder.kt:16–24` și `ExoplanetScreen.kt:525–545`
(etichete și contoare), `verify-spoc-export.py:13–46` (schema și XML).

## Măsurători înainte/după pe observații independente ca timp

[Manifest](review-coverage-products.tsv), [rezultate](review-coverage-results.tsv),
[manifest și rezultat pentru banda scurtă](short-review-products.tsv).
Cohorta numerică fixată are patru perechi de timp A/B pentru revizuirea
regiunilor și una pentru banda scurtă. Sunt **10 FITS originale** și nicio
efemeridă cunoscută folosită la căutare. B primește numai perioada, epoca
și durata fixate în A. Sectoarele A și B nu se suprapun. Cazurile
reutilizează gazde de control cunoscute; nu sunt o populație aleatoare de
ținte nule și nici o estimare de completitudine.

Regiuni separate verificate: **9 → 12**. TOI-270 și steaua activă nu
schimbă lista aleasă. La L 98-59 apare o regiune suplimentară la ~1,23 d,
dar repetarea rămâne incompletă; în producție această ramură este
folosită când semnalul dominant nu trece calea standard. La binara
eclipsantă TIC 309658221 o alternativă de ~11,39 d ar trece testul B de
3/3 cu 0 controale, deși ținta este o binară. **Nicio planetă suplimentară
promovată** de această modificare: acesta este un contraexemplu real la
eliminarea automată a filtrelor, nu un motiv pentru a recalibra după test.

Reproduce:

```sh
python3 repair_audit/planet_hunter/replay-review-coverage.py OUT
```

[Raportul separat de clasă de cadență](FFI_CADENCE_VALIDATION.md) rămâne
valabil. Calculele noi sunt replay de sursă numerică Kotlin pe JVM gazdă,
nu executare pe emulator, evaluare astrofizică întreg-populație ori
garanție că FFI de 200/600/1.800 s și seriile de 20 s sunt eligibile în
agentul autonom.

## Limite rămase și porți de lansare

- [Documentația NASA TESS SPOC](https://ntrs.nasa.gov/citations/20205008729)
  definește bootstrap-ul pe statisticile de eveniment ale pipeline-ului și
  numărul de tranzite. [Kepler DV](https://doi.org/10.1088/1538-3873/aab694)
  tratează aceeași familie TPS/MES, nu grila BLS a SINTESYS. Nu există un
  transfer valid de semnificație între ele. Pilotul local nu are seturi
  de calibrare și validare cu controale nule adjudecate. Următoarea
  experimentează un protocol fix A/B la nivel de țintă, cu controale
  independente și vetting complet, înainte de orice modificare a SDE.
- Rămân diferențele de cadență/produs, sistemele circumbinare, coada de
  alternative dincolo de cele trei regiuni, grilele pe durata fizică,
  rafinarea efemeridei, modele multiplanetare, toate combinațiile
  eligibile în producție și limitările de stocare ale rosterului. Un
  produs arhivat sau o cadență verificată la citire nu dovedește detecția.
- Registrul celor 1.276 de constatări și lista telefonului poziționează
  probele existente. Cele 566 de ID-uri fără descriere individuală
  nu pot fi adjudecate ghicind corespondența. Nu s-au declarat închise
  constatările fără dovadă, nu s-a dezactivat niciun test.
- Întreaga matrice Android 11–16, rotirea, fonturile și interfețele
  în patru limbi, telefonul fizic și semnarea pentru `com.syntesys`
  rămân condiții separate de publicare. Lotul nu semnează și nu publică.
