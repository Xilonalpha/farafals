# Reconcilierea registrului cumulativ și lotul de verificare

Bază de intrare: `cc1c9e3a693279229dc0c4bbc789fdfa99ece599`. Rulare reproductibilă:

```sh
python3 -B repair_audit/audit_registry/verify-registry.py
python3 -B repair_audit/audit_registry/census.py
```

La intrare: 1.276 ID-uri consecutive; 75 corecții verificate, 48 protecții
verificate, 113 parțial verificate, 1.038 fără verdict, 2 pentru experiment.
Există 709 descrieri individuale, iar 567 ID-uri apar doar ca apartenență la
un interval grupat. Dintre cele grupate, 566 așteaptă verdict și una este
parțială. Nicio potrivire ID-subpunct nu a fost inferată. Registrul rămâne un
inventar de constatări și probe, nu un număr de defecte deschise.

După acest lot: **79 corecții verificate, 57 protecții verificate, 119
parțiale, 1.020 fără verdict și 1 cu experiment restant (SCI-1228)**. Dintre
cele fără verdict, 454 au descrieri individuale și 566 doar descrieri
grupate. S-a schimbat verdictul pentru 19 rânduri: 18 fără verdict anterior
și SCI-1178, care a trecut din experiment în corecție verificată.

## Dovezi din lot, pe subsisteme

Rularea locală integrată: 688 teste JVM, 16 verificări Python, APK debug compilat și instrumentare Android compilată, nu executată.

- **Arhiva de cercetare:** cele patru intrări demonstrative legacy sunt
  ascunse la nivelul interogărilor Room chiar dacă operația de curățare nu
  a început. Testul deschide o bază reală Room de test cu ID-urile exacte și
  o intrare de control asemănătoare. Înregistrarea manuală cere o singură
  structură JSON obiect și rămâne explicit neverificată. Sintaxa nu
  autentifică proveniența.
- **Investigații:** ecranul nu mai poate consuma un ID returnat înainte de
  salvare; singurul apelant navighează din callback-ul de succes. Cheia
  rutei este disponibilă în `SavedStateHandle` pentru instanța ViewModel
  a destinației. Aceste constatări nu echivalează cu o rulare a navigării pe
  Android; traseul rămâne parțial verificat.
- **TSM/ESM:** [Kempton et al. (2018), secțiunile 3.1–3.2](https://par.nsf.gov/servlets/purl/10080934)
  definește metrici de triere spectroscopică, nu probabilități. Masa
  furnizată fără proveniență recunoscută nu mai conduce TSM sau înălțimea
  de scară. Se disting masa empirică, estimarea masă–rază, limita `Msini`
  și scenariul manual. Indicele derivat din prag nu e percentilă. ESM este
  comparat cu un calcul independent al raportului radiind la 7,5 µm.
  Incertitudinile maselor nu sunt propagate complet și compoziția
  atmosferică rămâne o ipoteză, nu o măsurătoare. Două benchmarkuri statice
  cu masă fără proveniență nu sunt tratate ca benchmarkuri TSM măsurate.
- **Microlentilă:** ponderile relative regularizează aritmetica fără a
  schimba obiectivul de minime pătrate; `χ²` folosește reziduuri
  standardizate înainte de pătrare. Reluarea calculelor nu reutilizează
  jurnalele numerice anterioare. Pe 5.025 rânduri reale
  [OGLE-2015-BLG-0001](https://www.astrouw.edu.pl/ogle/ogle4/ews/2015/blg-0001/phot.dat),
  implementarea Kotlin a obținut `tE=70.69540314394865 d` și
  `χ²=21967.37428576337`. Verificarea independentă
  [Python](../roman/verify-ogle-weighted-fit.py) recalculează parametrii
  liniari și reziduurile la forma estimată, cu abatere maximă a predicției
  de `1.11e-14` în unitățile fluxului relativ. Nu certifică optimul
  nonlinear, incertitudinile fizice, FAP sau performanța pe Android și nu
  este o observație Roman.

Lista separată pentru proprietar: [verificări pe telefonul fizic](../final_release/PHONE_ONLY_ACCEPTANCE_RO.md).
Emulatorul, testele științifice, CI și defectele software rămase nu sunt
transferate utilizatorului. GitHub Actions nu blochează reconcilierea statică
sau verificările științifice locale.
