# SINTESYS: validarea FAP la 1% și 0,1%

**Verdict:** proba de metodă este executată; niciun prag operațional nu este validat. Nu sunt introduse FAP individuale sau globale în aplicație. Motorul și interfața nu sunt modificate. Semnalul dintr-o curbă nu este adjudecat prin absența din catalog.

## Ce susține literatura

- [Kepler DR25, Thompson et al.](https://doi.org/10.3847/1538-4365/aab4f9) și [inventarul NASA](https://exoplanetarchive.ipac.caltech.edu/docs/Kepler_Data_Products_Overview.html): injecțiile estimează completitudinea, iar inversarea și reordonarea modelează alarmele în fluxul Kepler. Diferențele dintre cele două surogate contează; tabelele publice de evenimente transformate nu sunt curbe de intrare SPOC pentru motorul SINTESYS.
- [Kepler Data Validation, Twicken et al.](https://doi.org/10.1088/1538-3873/aab694): bootstrapul folosește statistici de eveniment unic după eliminarea semnalelor identificate, pentru statistica și preprocesarea Kepler. Nu produce o rată transferabilă unei căutări BLS TESS.
- [TESS, Kunimoto et al.](https://doi.org/10.3847/2515-5172/acb149) și [LEO-Vetter](https://doi.org/10.3847/1538-3881/ae070a): pileup-uri de perioade apar din instrument și variație astrofizică. Inversarea/reordonarea sunt controale de fiabilitate ale catalogului lor, nu dovezi că fiecare TIC nu are semnal; fiabilitatea catalogului nu este FAP per căutare.
- [Pont et al.](https://doi.org/10.1111/j.1365-2966.2006.11012.x), [Carter și Winn](https://doi.org/10.1088/0004-637X/704/1/51), [Politis și Romano](https://doi.org/10.1080/01621459.1994.10476870): zgomotul corelat afectează pragurile; bootstrapul pe blocuri presupune o dependență locală care poate fi conservată și, în forma clasică, condiții de staționaritate. Un AR(1) este un model de contrast, nu un substitut automat pentru componente nestationare, cozi sau efecte comune de cameră/sector.
- [Mullally et al., stele standard](https://doi.org/10.3847/1538-3881/ac4bce) și [MAST TESS-SPOC](https://archive.stsci.edu/hlsp/tess-spoc): variabilitate nedetectată la o sensibilitate finită nu înseamnă absența tranzitelor. Produsele FFI de 200 s și curbele SPOC de 120 s trebuie tratate ca straturi diferite; reducerea aceleiași imagini nu creează replici independente.

## Probă observată, perechi și independență

Eșantionul experimental are 12 TIC și 12 sectoare distincte din listele oficiale SPOC de 120 s. Listele complete sunt autentificate prin SHA-256 în `pilot_2026_12_19_roster.json`; rosterul a fost fixat înainte de descărcarea curbelor sau examinarea scorurilor (SHA-256 `0b405f61d624215fc161497b6fd515ccd387e92e4cb2cc5439cff0a0d769a0d2`). S-a ales o țintă per sector folosind ordonare hash deterministă și excluzând TIC-urile din probele vechi. Catalogul de planete nu a fost folosit ca etichetă. Lotul de dezvoltare și cel de evaluare au câte șase TIC-uri și sectoare disjuncte. Aparatul, epoca, selecția SPOC și erorile comune pot totuși produce dependență. Cele 12 ținte au fost excluse din eligibilitatea viitoare de calibrare.

Proba folosește parserul FITS, filtrul QUALITY zero, detrendul, grila BLS și căutarea reziduală reală Kotlin, extrase textual din clasa de producție. Doar adaptorul offline și transformările de intrare sunt noi. Fiecare produs rămâne un singur domeniu de căutare; se ia maximul necenzurat peste perioade/durate/epoci și toate trecerile reziduale executate. Scările de timp/golurile și timpul produselor nu se inventează. Variantele pereche: originală, inversată, blocuri de 2/12 h, AR(1) gaussian segmentat, o injecție box de 2.000 ppm/3,71 zile/durată 2,4 h. Blocurile resamplează perechile flux–eroare în segment; nu traversează goluri. Segmentele scurte sunt lăsate intacte când un model nu este definit; un eșec nu se înlocuiește cu o reluare aleasă după rezultate. Injecția este sensibilitate punctuală, nu o rată de recuperare generală și nu un control nul.

## Pragurile stricte și căutările multiple

Pragul nominal este un plafon, nu ținta acceptată cu inflație de 50%. Protocolul vechi rămâne un ecran istoric de toleranță, nu un prag de producție. Modul nou fixat înainte de date selectează rangul conservator la 70% din plafon, apoi verifică limita superioară binomială unilaterală Clopper–Pearson de 97,5% pentru o probă neatinsă, sub independență condiționată. Cu două faze, bugetul total de eroare este 5% prin Bonferroni. Comparațiile egale cu limita nu sunt respingeri. Nu se validează prin alegerea pragului după evaluare sau prin oprire opțională.

| Plafon | Rang operațional de proiectare | Referință / validare | Respingeri maxime | Putere condiționată de rata de proiectare | Minim matematic cu zero |
|---|---:|---:|---:|---:|---:|
| 1% | 0,7% | 10.000 / 12.000 | 98 | 94,10% | 368 |
| 0,1% | 0,07% | 100.000 / 120.000 | 98 | 94,04% | 3.688 |

Numerele sunt proiectare sub modelul IID, nu observații sau garanții. Loturile de referință și validare sunt separate. Faza 0,1% începe numai după ce dovada de 1% a fost verificată independent și ancorată extern, pe un lot nou care nu refolosește ținte sau blocuri de validare. Un hash al unei dovezi nu dovedește conținutul ei științific. Dacă numai câteva blocuri independente sunt disponibile, țintele corelate din acele blocuri nu pot satisface aritmetica IID; ar fi necesar un model de validare la nivel de bloc, preregistrat și verificat extern, fără echivalare mecanică a numărului de fișiere cu numărul de blocuri.

Un maxim acoperă testele din căutarea fixată, nu o familie nedeclarată de căutări repetate/apăsări de buton. Pentru o familie planificată de TIC-uri, Holm poate controla eroarea de familie numai din valori p marginale deja valide; nu estimează probabilitatea observată ca o alarmă oarecare să fie falsă. FAP zgomot-only nu este probabilitate de planetă sau probabilitate de scenariu astrofizic fals pozitiv.

## Condiția concretă care lipsește

Nicio curbă din această probă nu are o adjudecare independentă pentru null-ul **detectabil** definit prin adâncime–durată–perioadă; zero din cele 12 TIC sunt eligibile. Într-un amestec necunoscut, rata observată q = (1−π)p₀ + πp₁ nu identifică p₀ fără informație despre prevalența și rata semnalelor reale. Nu există astfel justificare să se mărească n prin transformări ale aceleiași stele sau să se declare toate TIC-urile din afara catalogului negative. Sursele verificate nu au furnizat cohorta necesară în acest lot; acest lucru nu afirmă că o asemenea cohortă nu poate fi construită într-un studiu dedicat.

## Reproducere

Folosește directorul de dovezi cu `roster.json`, `products-SHA256SUMS.txt` și `fits/` (disponibil în arhiva auditului). Din rădăcina sursei:

```sh
python3 -m unittest discover -s repair_audit/residual_replay
python3 repair_audit/residual_replay/strict_fap_stages.py
python3 repair_audit/residual_replay/fap_method_pilot.py /cale/catre/dovezi \
  --roster-sha256 0b405f61d624215fc161497b6fd515ccd387e92e4cb2cc5439cff0a0d769a0d2
```

Dovezile de planificare, logurile Kotlin, digesturile, căutările multiple și rapoartele sunt distincte de orice calibrare științifică validată.

## Rezultatul executat

Kotlin 2.0.21, OpenJDK 21.0.13.1. Cele 12 fișiere au furnizat 194.964 de cadențe acceptate pe curbele observate și 38.418 puncte după grupare. Toate 72 de rulări pereche au reușit, cu 120 de treceri BLS totale. Cifrele nu reprezintă 72 sau 120 de ținte.

| Variantă | Prag intern BLS depășit pe prima trecere | Maximul SDE a crescut după treceri reziduale |
|---|---:|---:|
| Observată | 6/12 | 4/12 |
| Inversată | 6/12 | 2/12 |
| Blocuri 2 ore | 2/12 | 1/12 |
| Blocuri 12 ore | 6/12 | 4/12 |
| AR(1) | 7/12 | 3/12 |
| Injecție | 11/12 | 3/12 |

Blocurile de 2 ore au dat două depășiri în dezvoltare și zero în evaluare; blocurile de 12 ore au dat una în dezvoltare și cinci în evaluare. Nu s-a ales o lungime de bloc după acele rezultate. Acordul efemeridei injecției s-a găsit la 8/12 (5/6 în dezvoltare, 3/6 în evaluare), cu toleranță de perioadă ±2% și centre aliniate în ±0,10 zile pentru cel puțin 80% din minimum trei tranzite eșantionate. Nici P/2, nici 2P nu au întrunit toleranța de perioadă la un vârf reținut pentru acest unic model injectat. Acest rezultat nu validează excluderea armonicelor în general. Autocorelația în segmentele observate (produs scalar normalizat la lag 1, calculat pe fluxul deja filtrat de tendința lentă) a variat între 0,010 și 0,904; pentru AR(1) între −0,008 și 0,667. Cozile la trei scări robuste au fost între 0,065% și 1,246% în original, până la 4,052% în AR(1). Aceste discrepanțe și cele patru maxime mărite pe curbele originale arată concret de ce nu trebuie copiat un prag din primul pas sau dintr-un singur surogat.

Rezultatele calculului sunt în `pilot_2026_12_19_trace.tsv` și `pilot_2026_12_19_summary.json`. Un prag intern BLS depășit este un semnal de examinat; nu este o alarmă falsă dovedită.
