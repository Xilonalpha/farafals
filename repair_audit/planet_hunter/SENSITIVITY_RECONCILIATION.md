# Hunter: limitele de sensibilitate și păstrarea semnalelor nepromovate

Acest lot continuă registrul cumulativ de 1.276 de constatări pe
`integration-rc123`. Nu modifică motorul de promovare sau metoda FAP;
corectează pierderea dovezilor dintre execuții. Auditează traseele centrale
BLS, reziduale, de selecție, de transport și de validare, fără a revendica
inventarierea exhaustivă a tuturor fișierelor indirecte.

## Ce s-a corectat

Înainte, ieșirea găsită prin BLS într-un traseu sub prag putea păstra numai
puterile de grilă, iar sumarul ultimei ținte era suprascris la următoarea
țintă. Sunt păstrate acum perioada **de probă**, epoca BTJD, durata,
adâncimea și SDE descriptivă ale casetei dominante (când aceasta există),
numărul de epoci din A și produsele FITS A/B cu amprente. Fără un fit fizic
admisibil nu se scrie un fit fictiv. Un tranzit individual nu capătă o
perioadă dovedită.

Fișa nepromovată ajunge pe disc sub o cheie SHA-256 înainte să avanseze
cursorul. Repetarea acelorași octeți nu multiplică fișa. O scriere sau o
verificare eșuată raportează o problemă de stocare, nu o țintă analizată.
Fișele sunt separate de rezultatele promovate și nu servesc drept intrări
pentru alerte, măști, deduplicarea candidaților sau FAP. Un avertisment de
eclipsă ori control este dovadă contrară posibilă, nu o respingere
astrofizică definitivă. Exportul existent poate include ultima fișă prin
sumarul rulării; nu pretindem că exportă integral noua arhivă internă.
Comportamentul după întreruperea curentului electric nu este certificat.

## Registrul limitelor cercetate

[Registrul](HUNTER_LIMIT_REGISTER.tsv) conține **33** intrări la acest
checkpoint, față de **19** la intrare. Sunt 15 deschise, 6 parțiale, 3
protecții de triere de păstrat până la validare, 4 păstrate ca limite
condiționale/controale, 2 bugete deja segmentate, 1 helper legacy inactiv,
1 pierdere de dovezi corectată și 1 prag păstrat cu acces la măsurătorile
nepromovate. Corecția nu elimină un prag numeric de sensibilitate și nu
pretinde recuperări planetare suplimentare. Nu îi atribuie arbitrar un
ID SCI dintr-un interval descris numai în grup.

- **Cadențe:** [NASA TESS](https://heasarc.gsfc.nasa.gov/docs/tess/data-products.html)
  distinge seriile țintite de 20/120 s de imaginile full-frame de
  1.800/600/200 s după ciclu. [MAST](https://archive.stsci.edu/missions-and-data/tess)
  descrie arhiva și produsele. O cadență FFI documentată nu înseamnă o curbă
  țintită, nici validarea modelului SINTESYS pe acel produs. Traseul
  autonom verificat aici rămâne SPOC 120 s. Serii de 20 s și produse FFI
  cer selecție, calitate, integrarea expunerii și controale adecvate.
- **Grila:** [Kovács, Zucker și Mazeh](https://arxiv.org/abs/astro-ph/0206099)
  și [Ofir](https://doi.org/10.1051/0004-6361/201220860) argumentează
  că forma, durata și acoperirea ferestrei contează. Cele 256 binuri și
  duratele de 1–25 binuri sunt ale implementării existente, nu limite
  fizice. [TLS](https://arxiv.org/abs/1901.02015) este comparator de
  sensibilitate; pragurile sale și SDE locală nu sunt FAP transferabile.
- **Promovarea:** minimele 0,6/0,35 zile, intervalul 100–30.000 ppm,
  SDE 6/7, pragul de 3/4 evenimente, 65% retenție și veto-ul la TIC binar
  nu sunt legi fizice. Rămân explicit restricții de producție sau limite
  experimentale, nu sunt relaxate pe baza acestui lot.

## Control reproductibil: opt fișiere FITS reale

`python3 repair_audit/planet_hunter/replay-unpromoted.py OUT_DIR`

Manifeste și SHA-256 din [cohorta arhivată](population-manifest.tsv).
Test țintit de patru gazde cunoscute, nu populație pentru calibrare. Codul
numeric Kotlin extrage aceleași metode de parsare, detrending și căutare;
rularea este pe JVM gazdă. Nicio perioadă publicată nu este transmisă
căutării. B furnizează numai limita geometrică a domeniului, nu o detecție
independentă. [Jurnal numeric](unpromoted-real-results.tsv).

| Țintă | Rezultat descriptiv, fără promovare din acest test |
|---|---|
| Kepler-1031 b | Un eveniment acceptat de screening-ul motorului; caseta de probă 3,56673 zile **nu este** perioada măsurată a planetei. |
| Kepler-785 b | 1,97326 zile vs 1,97376 zile în manifest; circa 35.246 ppm, SDE 3,65, în afara pragului de adâncime și sub pragul Hunter A. Nu confirmă o recuperare independentă. |
| HAT-P-68 b | 2,29935 zile vs 2,29841 în manifest; circa 26.336 ppm și SDE 7,76. Doar verificarea din A, fără verdict de promovare. |
| K2-183 b | Perioada publicată 0,469285 zile este în afara domeniului de producție. Caseta de 11,9734 zile nu identifică planeta. |

Niciun rezultat nu stabilește completitudinea, rata detecțiilor false,
probabilitatea existenței unei planete, o nouă descoperire sau o campanie
Android. Setul separat de controale existente rămâne în
[raportul populației independente](INDEPENDENT_SECTOR_POPULATION.md).
Regresiile sintetice pentru păstrarea fitului și integritatea stocării
testează software-ul, nu sensibilitatea observațională.
