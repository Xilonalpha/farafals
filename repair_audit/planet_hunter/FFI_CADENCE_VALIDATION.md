# Replay pe FITS reale: cadența TESS și filtrul de detecție

Bază de cod: `8a64b984fed5a314872f2854d0cb38a2d68f224f`. Nicio schimbare
în traseul Android: selecția autonomă, pragurile de promovare, notificările
și FAP rămân neschimbate.

## Protocol și proveniență

- Eșantion FFI fixat înainte de citirea fluxului: TIC 261136679 (Pi Mensae)
  și 150428135 (TOI-700), sectoarele 1/2, 27/28, 67/68. Păstrăm sectoarele
  fără produs; nu le înlocuim pentru a îmbunătăți retrospectiv rezultatul.
- Produse [MAST TESS-SPOC FFI](https://stdatu.stsci.edu/hlsp/tess-spoc) de
  la copia [oficială STScI pe S3](https://registry.opendata.aws/mast-tess-spoc/).
  [Manifestul](ffi-cadence-manifest.tsv) fixează URL, dimensiune și SHA-256;
  [listările arhivate](ffi-cadence-listings.json) păstrează răspunsurile
  exacte și permit reverificarea celor trei prefixe fără un fișier LC
  unic în acest lot. Nu sunt afirmații despre orice altă reducere sau
  despre disponibilitatea permanentă a arhivei.
- Produsele țintite 20 și 120 s pentru Pi Mensae S27/S28 vin din
  [manifestul separat](ffi-targeted-match-manifest.tsv), fără parametrii
  orbitali ai catalogului în program. Aceleași două sectoare la cadențe
  diferite pot conține expuneri suprapuse. Sunt comparatori de metodă, nu
  replici distincte ale aceleiași descoperiri.
- Parserul Kotlin verifică TIC, sector, TIMEDEL, PDCSAP, QUALITY și erori.
  Comparam cadența declarată cu distanța mediană dintre punctele utilizate
  efectiv, cu și fără grupare. Nu tratăm TIMEDEL drept timpul efectiv
  de integrare al fiecărui punct: [NASA distinge produsele țintite și FFI](https://heasarc.gsfc.nasa.gov/docs/tess/data-products.html).
- Perioada este aleasă orbește în A. B furnizează limita superioară
  geometrică a grilei și, după fixarea perioadei, epocii, adâncimii și
  duratei, evaluarea la faza prezisă. Nu ajustăm nimic după fluxul din B.
  SDE nu este probabilitate; controalele de fază nu oferă o calibrare FAP.

## Rezultate FFI

Din 12 poziții fixate, **9 FITS** trec verificările de metadate; **3
perechi** FFI A/B sunt evaluabile. Pentru ambele stele lipsește produsul
S2, deci **1.800 s este validat la citire, nu la recuperare între
sectoare**. La 600 s, Pi Mensae are vârful în capătul benzii la 11,65962 d
și 0/2 tranzite susținute (un control avertizează). TOI-700 are 7,46902 d,
0/2 în B, fără recuperare. Pentru 200 s există doar perechea Pi Mensae.

**Pi Mensae c, S67 → S68, FFI de 200 s:** BLS orb găsește 6,273108 d,
269,55 ppm, cu **3/3** evenimente fixe susținute în B și **0** lovituri
în controalele de fază. Perioada e la aproximativ 7,6 minute de
[valoarea de referință NASA de 6,267823 d](https://exoplanetarchive.ipac.caltech.edu/overview/HD%2039091).
Este o recuperare de diagnostic pentru o planetă **cunoscută**, nu o
promovare: scorul A **SDE 5,531** rămâne sub pragul 6. Mai mult, produsul
FFI de 200 s este în afara traseului autonom de 120 s. Rezultatul
izolează două bariere distincte. Un singur control pozitiv nu justifică
eliminarea niciuneia.

Aceleași FITS de 200 s oferă 8.696/9.064 puncte native. Gruparea standard
le reduce la 2.899/3.022, cu distanța mediană de aproximativ 600 s, nu
200 s. Diferența expune o pierdere de rezoluție; nu măsoară singură
câștigul de sensibilitate la o populație.

## Comparația țintită: aceleași sectoare, cadențe diferite

Pe Pi Mensae S27/S28, cele 4 FITS țintite (20/120 s) trec verificarea
metadatelor. La 20 s sunt păstrate nativ 96.294/87.627 puncte, iar
gruparea revine la 3.567/3.506, cu distanțe mediane de aproximativ
561/519 s. Scopul curent de producție cere 1.200–50.000 și ar exclude
ambele curbe de 20 s și din cauza numărului de rânduri, nu doar a
cadenței. La 120 s sunt 16.155/15.188 puncte native, iar gruparea
folosește 3.231/3.038 la circa 600 s.

Niciuna dintre căutările țintite pe aceste două sectoare nu promovează
planeta: 20 s dă 6,16457 d (SDE 2,86; 0/3 în B; control pozitiv), iar
120 s dă 11,69654 d (SDE 3,32; 0/2 în B; control pozitiv). Asta
arată că a schimba cadența nu garantează recuperarea, nici măcar pe o
gazdă cunoscută. Perechea FFI de 200 s care repetă semnalul provine din
alte sectoare, deci comparația nu izolează cauzal cadența.

Total: 13 FITS citite în 5 clase de cadență și 5 perechi A/B
evaluate, dintre care niciuna nu trece împreună filtrele A și B.

## Reproducere și limite

```sh
python3 repair_audit/planet_hunter/replay-ffi-cadence.py OUT
```

[Raportul numeric](ffi-cadence-results.tsv) include rânduri PRODUCT
(metadate, cadență, număr brut, calibrat, nativ și grupat) și PAIR
(domeniu, grilă, fit A, prag A și rezultat predictiv B). `NA` este
necunoscut, nu zero. Traseul este un replay al codului numeric Kotlin pe
JVM (Kotlin 2.0.20/JDK 21), nu Android, FFI autonomous discovery, test
orfan ori certificat de promovare. Nu s-au rulat veto-ul morfologic
complet, asocierea de catalog, injecții sau o populație nulă independentă.
Nu se schimbă verdictul niciunui ID SCI din registrul cumulativ.
