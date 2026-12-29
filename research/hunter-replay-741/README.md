# SINTESYS · rezultatele experimentului Hunter din 27 decembrie 2026

**Decizie științifică.** Păstrăm metoda Kotlin standard. În acest experiment nu am demonstrat o îmbunătățire a sensibilității la aceeași rată de alarmă falsă. FAP, FPP și NFPP rămân indisponibile. Nu am deschis populațiile de validare și nu am produs o alertă astronomică.

## Ce s-a executat

Am pornit din [741a316](https://github.com/Xilonalpha/farafals/commit/741a316a0643c757568a5393c637f7360fc345cf), după verificarea [rulării native anterioare](https://github.com/Xilonalpha/farafals/actions/runs/51965256565). Am izolat experimentul pe `research-hunter-replay-741a316`. [Designul cu șase injecții](https://github.com/Xilonalpha/farafals/commit/f8dac3244fa963c4eb79cf53bfaf3c758521385f) precedă rezultatele. [Primul lot](https://github.com/Xilonalpha/farafals/commit/632373d0df2d255c0c8d3a5f7bc6c7dbe98fd34c) conține motorul de test și primele măsurători. [Corecția jurnalului și experimentele suplimentare](https://github.com/Xilonalpha/farafals/commit/371b4806bb6e96ff55877ede1e9b63a30dc88545) sunt pe aceeași ramură.

Am compilat local clasele numerice originale Kotlin, backendul C Astropy BLS prin JNI și copia instrumentată cu numărători de ferestre. Am folosit două produse SPOC de dezvoltare publicate deja în depozit, TIC 150428135, sectorul 1 pentru descoperire și sectorul 3 pentru verificare. Amprentele fișierelor FITS corespund celor din protocolul anterior. Parserul a admis **18.279 și 12.370 de cadențe**, la cadența nominală de 120 de secunde, PDCSAP, QUALITY zero și erori măsurate.

Am executat grilele standard, scurtă, ultrascurtă și densă, selecția de perioade din A, reevaluarea Kotlin și JNI, rafinarea coerentă eligibilă, testele de morfologie, controalele de fază, analiza armonică, verificarea în B și căutarea reziduală. Am înregistrat și evaluări auxiliare care pot fi omise de politica adaptivă a aplicației. Nu am executat coordonarea Android, verificarea integrală a cataloagelor, inspecția spațială individuală a candidatului și toate ramurile de campanie. Nicio decizie de promovare nu derivă din această reluare.

## Ce au recuperat metodele

Injecțiile sunt dreptunghiulare, multiplicative și preced eliminarea tendinței. Am păstrat timpii și erorile observațiilor. Toate cele șase cazuri împart aceeași stea. Criteriul diagnostic fixat este o eroare a perioadei de cel mult 1% și o abatere circulară a epocii de cel mult jumătate din durata injectată.

| Perioada injectată, zile | Adâncime, ppm | Kotlin a identificat perioada și faza | SDE în A | Tranzite susținute în B | Rezultat numeric standard |
|---|---:|---|---:|---:|---|
| 2,317 | 250 | Nu | 4,130 | 0/2 | Sub pragul A |
| 4,731 | 250 | Nu | 4,262 | 0/2 | Sub pragul A |
| 2,317 | 800 | Da | 6,086 | 3/8 | Alertă la faza 0,75 |
| 4,731 | 800 | Da | 5,126 | 0/4 | Sub pragul A |
| 2,317 | 3.000 | Da | 8,218 | 8/8 | Alertă la faza 0,75 |
| 4,731 | 3.000 | Da | 7,292 | 4/4 | Trece filtrele numerice |

Fracțiile B se raportează la predicția fixată de câștigătorul din A. B a fost verificat și pentru cazuri sub prag, ca diagnostic separat. Pe curba fără injecție, SDE a fost 4,275 și nu s-a trecut de A.

- Kotlin standard, grila densă și maximul JNI dintre propunerile A au recuperat fiecare 4 din 6. JNI reutilizează propunerile Kotlin. Testul nu compară două căutări globale independente.
- Rafinarea coerentă a avut 4 recuperări, o nerecuperare și o grilă indisponibilă între cele șase injecții. Și curba originală a dat `INVALID_GRID`. Pentru ambele cazuri, durata seminței corespunde unei singure celule din 256. La capătul superior al intervalului local, durata acoperă sub două celule din 512. Am păstrat condiția geometrică și valoarea indisponibilă.
- Verificările suplimentare pe seriile aplatizate cu metoda de referință și Wotan reproduc ambele alerte și singura repetare completă. În testul retrospectiv cu aceeași geometrie A pe B fără injecție, ambele alerte la 0,75 erau deja prezente. La geometria exactă injectată, pentru 800 ppm și 4,731 zile se obțin 3/4 în loc de 0/4. Corectarea exclusivă a efemeridei ar fi insuficientă.
- Cele șase treceri cu masca adevărată injectată sunt teste deliberate ale codului rezidual. Separat, după aplicarea filtrelor numerice, singurul caz eligibil a continuat cu masca dedusă exclusiv din A, la 4,73346 zile. Au rămas 17.172 și 11.628 de cadențe. SDE rezidual 4,17553 este sub pragul 7. Nu se poate susține un al doilea semnal. Acest test ulterior nu intră în comparația prospectivă.

## Persistență și verificare separată

În versiunea de la 741a316, expirarea intervalului după înregistrarea nominalizării native putea lăsa A fără dovada JNI. Am reprodus `ORIGINAL_NATIVE_INVOCATION_NOT_RETAINED` cu FITS reale. În modul de cercetare, codul corectat scrie și recitește A, calculează dovada asociată, apoi publică perechea printr-o singură redenumire atomică pe același sistem de fișiere. Verificarea anulării rămâne activă. Controlul intervalului revine înainte de B. Testul de reluare a constatat **0 reapelări ale nominalizării A și 1 evaluare B**. Un proces oprit înainte de publicare lasă o încercare provizorie izolată. Reînceperea unei asemenea încercări nepublicate recalculează A. Jurnalele vechi incomplete nu sunt completate retroactiv. Am modificat numai ramura experimentală.

Am verificat 14 teste JUnit în procese separate, două coruperi intenționate ale jurnalului și 11 teste Python de integritate și limite. Opririle JVM după 1.577 din 3.154 și 1.351 din 2.702 de perioade au produs după reluare exact aceiași octeți în 339, respectiv 27 de fișiere ca execuțiile continue. Nu s-a testat o pană de alimentare sau un dispozitiv Android. Metoda presupune un singur proces care scrie în directorul privat, la fel ca workerul.

În cele 14 treceri numerice distincte s-au executat 56 de grile, 187.740 de evaluări de perioadă, 2.774.662.192 de ferestre cu informație finită în grilele Kotlin, 168 de ranguri JNI și 370 de reevaluări Kotlin cu perioadă fixă. Numărătorile includ teste și grile suprapuse. Cititorul Python a reconstruit independent maximele și SDE din valorile ordonate, a verificat numărătorile, amprentele, rezultatele native, restricțiile de morfologie și repetările. Acest prim cititor verifică înregistrările, inclusiv rangurile fixe, fără a reexecuta fotometria.

### Recalculare independentă pornind din FITS

Am scris și un al doilea calcul. [Cititorul Python](physical.py) citește direct tabelele binare, aplică aceleași injecții, normalizează folosind mediile grupate, medianele și interpolarea și reconstruiește măștile. Nu încarcă motorul Kotlin. Un [nucleu C++ separat](fold.cpp) calculează scorurile din diferențe de sume cumulative. [Rezultatele](PHYSICAL.json) reproduc intrările JNI bit cu bit pentru toate cele 14 treceri, toate numărătorile de ferestre, poziția maximului pe fiecare grilă, 370 de reevaluări fixe și 2.452 de verificări ale numărului de evenimente acoperite și susținute în B, inclusiv fazele de control. Diferența absolută maximă între scoruri a fost sub 3,15 × 10⁻¹⁸, iar cea de SDE sub 8,18 × 10⁻¹⁴. Pentru cele 168 de propuneri JNI, [calculul separat NumPy](phase.py) reproduce toate cele șapte valori returnate de fiecare apel și numărătorile de ferestre verificate. Aceste calcule nu reimplementează toate deciziile Android sau rafinarea coerentă în întregime.

**Limita reconstrucției.** Maximele pe metode au unități diferite. Un scor comun cere întreaga succesiune de decizii a workerului și distribuțiile de referință independente pe metodă. `Terminal.kt` verifică asocierea evenimentelor, rezultatele lipsă, suprapunerea grupurilor declarate și transformarea pe ranguri. Proba este sintetică. Proveniența declarațiilor de independență trebuie certificată extern. Câmpurile reale pentru rang global și probabilități rămân nule.

## Tranzite care traversează faza zero

Am identificat o problemă la capătul grilei în [implementarea nativă arhivată](../../app/src/main/cpp/astropy/bls.c). Tabloul folosește indici de la 1. Copierea începe la ultima celulă a perioadei și acoperă numai zece celule, deși durata cea mai mare ocupă 250. Astfel, unele ferestre care trec peste faza zero lipsesc sau nu conțin exact punctele corespunzătoare. În proba fără zgomot, deplasarea aceleiași ferestre de 120 de celule peste faza zero a micșorat scorul istoric de la 2.160 la 1.191,66. Cu faze circulare complete scorul a rămas 2.160. La cele 168 de propuneri din primul experiment nu s-a schimbat niciun câștigător și nu a existat o diferență materială de scor. [Comparația](PHASE.json) cuprinde 10.252.200 de ferestre nominale istorice și 10.752.000 circulare. Acestea sunt evaluări condiționate de perioadele propuse.

Am fixat [experimentul de verificare](https://github.com/Xilonalpha/farafals/commit/3cf6fb3ab9f70eae70c43c967447004ea38d9e7e) înaintea celor 32 de probe noi pe FITS. [Varianta Kotlin/JNI separată](https://github.com/Xilonalpha/farafals/commit/6c0b9d5c094bd4cc438faa0d9e31162598170459) verifică toate cele 2.560 de poziții pentru fiecare dintre cele 25 de durate. Nu am schimbat biblioteca aplicației. Ambele variante au primit perioada injectată. Comparația măsoară efectul geometric al tratării fazei zero pe o singură gazdă. Nu estimează sensibilitatea la căutarea oarbă.

| Rezultat pe [32 de perechi](EDGE.json) | JNI original | JNI circular |
|---|---:|---:|
| Epoci în toleranță | 32/32 | 32/32 |
| Eroare mediană absolută a epocii | 9,53 minute | 1,27 minute |
| Aceeași eroare pentru cele 20 de tranzite care traversează faza zero | 22,45 minute | 1,02 minute |
| Repetări complete în B | 16/32 | 14/32 |
| Alerte de control în B | 4/32 | 9/32 |

Scorul s-a modificat în toate cele 20 de probe care traversează marginea și în niciuna dintre celelalte 12. Cele două pierderi de repetare sunt la 2,317 zile și 3.000 ppm, cu deplasările 0 și +0,25 din semidurată. Ambele variante susțin 7/7 evenimente în fiecare caz. Varianta circulară întâlnește la faza 0,75 o alertă care apare și pe B fără injecție, folosind aceeași geometrie. Această ultimă comparație este retrospectivă. Păstrăm veto-ul. Nu atribuim alertele unei cauze fizice fără dovezi suplimentare. Calculul Python separat a reprodus cele 64 de rezultate JNI și verificările B. Două execuții separate ale testului au dat fișiere brute identice.

## Calibrare

**FAP.** [Evaluarea anterioară a lotului de referință](../terminal-calibration-criteria-20261225/REFERENCE-QUALIFICATION.md) distinge 9.978 de reluări parțiale executate, 22 incomplete și 4.475 de cazuri cu metadate promițătoare. Niciunul dintre cele 10.000 nu are simultan dovada independentă a ipotezei nule, independența blocului observațional și statistica întregului flux. Un catalog de evenimente precum [ExoMiner++](https://doi.org/10.3847/1538-3881/ae03a4) nu certifică absența semnalelor în întreaga apertură și în ambele sectoare. [Lilith-4](https://archive.stsci.edu/missions-and-data/tess/data-products/lilith-4) oferă date simulate. Experimentele de tip [LEO-Vetter](https://doi.org/10.3847/1538-3881/ae070a) nu furnizează automat controale independente pentru acest motor.

Am reprodus 199 simulări ale modelului marginal și aceleași 199 de semințe cu reestimare bootstrap pe perechea publică în reprezentarea grupată din experimentul anterior. Numărătorile pentru energia inferioară, superioară și maxim au fost 181/18/2 și 179/20/2. Niciunul dintre cele trei teste nu a semnalat abatere la limita prestabilită. Un singur obiect nu permite verificarea zgomotului comun al detectorului, a distribuției extreme a motorului sau a adevărului nul. Rezultatele nu adaugă nicio unitate în calibrare.

A 70-a valoare în ordine descrescătoare și depășirea strictă au fost testate pe 10.000 de valori construite. La 12.000 de unități, calculul binomial exact și cel beta Clopper–Pearson confirmă limita unilaterală de 97,5%. Pentru 98 de depășiri limita superioară este 0,994365%, pentru 99 este 1,003506%. Acestea sunt exemple aritmetice. Cele 12.000 și cele 290 de observații protejate rămân închise.

**FPP.** Am refăcut normalizarea în domeniul logaritmic pe rezultatele publice pentru TOI-1235 b, HAT-P-18 b și două binare. În cele 16 combinații de buget și inițializare, diferența maximă față de calculul zecimal la precizie 85 a fost sub 3,56 × 10⁻¹⁵ în logaritm. La 100.000 de extrageri, clasa dominantă a coincis pentru ambele inițializări cu eticheta arhivată a fiecărui obiect. Raportul șanselor la HAT-P-18 b variază cu 7,975 ordine de mărime. Verificarea separată a celor patru perechi de semințe din studiul de convergență reproduce numai 3/15 scenarii stabile în fiecare tratament și 0/5 contraste stabile. Aceasta este o verificare numerică a datelor arhivate. Nu există validare probabilistică independentă.

**NFPP.** Am citit 14 fișiere FITS de model PRF, câte 81 de plane subpixel, și am reconstituit 86 de perechi de limite pentru 22 de vecini, trei aperturi și patru convenții de poziționare. Două comparații din 88 lipsesc din cauza mișcării proprii insuficient documentate pentru un vecin. Am adăugat un calcul conservator care permite eclipsarea simultană a tuturor vecinilor enumerați. În sectorul 20, varianta de coordonate deplasate cu 44 de coloane, contribuția maximă individuală în modelul perturbat este 0,38961 din adâncimea evenimentului. Suma limitelor este 0,97084. O creștere comună de circa 3,0% a rapoartelor de flux ar duce această sumă la 1. Valorile sunt condiționate de modelele finite. Nici astrometria completă, nici fracția fizică totală de flux cuprinsă în model și nici observațiile independente nu sunt certificate. Rămân 22/22 cazuri nerezolvate și zero excluderi fizice.

## Reproducere locală

Directorul curent este rădăcina depozitului. Sunt necesare Linux, Bash, GCC și G++ cu OpenMP, JDK 21, Kotlin JVM 2.0.21, Python 3.12, NumPy și SciPy. Am folosit GCC 14.2.0, NumPy 2.3.5 și SciPy 1.17.0. `K` indică directorul cu bibliotecile compilatorului enumerate în `TOOLCHAIN.sha256`. `MODULES` indică memoria locală Gradle `modules-2/files-2.1` cu aceleași dependențe și JUnit 4.13.2, Hamcrest Core 1.3. `JAVA_HOME` indică JDK. Folosiți un director de ieșire nou. Scripturile nu descarcă date. Compilarea folosește doar funcția originală de normalizare TIC din fișierul dependent de Android. Nu construiește pachete ale aplicației.

```bash
D=research/hunter-replay-741
sha256sum --quiet -c "$D/ARCHIVES.sha256"
bash "$D/run.sh" replay-out
bash "$D/check-journal.sh" replay-out
bash "$D/controls.sh" replay-out >replay-out/CONTROLS.json
python3 "$D/test_replay.py" replay-out/clean
python3 "$D/evidence.py" >replay-out/EVIDENCE.json
python3 "$D/neighbors.py" >replay-out/NEIGHBORS.json
python3 "$D/boundaries.py" >replay-out/BOUNDARIES.json
g++ -std=c++17 -O3 -fopenmp -ffp-contract=off -Wall -Wextra -Werror -fPIC -shared "$D/fold.cpp" -o replay-out/fold.so
python3 "$D/physical.py" replay-out >replay-out/PHYSICAL.json
python3 "$D/phase.py" replay-out >replay-out/PHASE.json
bash "$D/edge.sh" replay-out
bash "$D/compare.sh" replay-out
```

Rulați Python cu aserțiunile active. Fișierele JSON de referință permit comparația cu rezultatele din directorul de ieșire. Pentru o reproducere pe aceeași platformă se pot folosi comenzile din `compare.sh`. Amprenta bibliotecii native depinde de compilator și face parte din dovada execuției. O potrivire a amprentelor locale de reluare și o calibrare statistică sunt dovezi diferite. Nu există autorizare de deschidere a validării în aceste scripturi.
