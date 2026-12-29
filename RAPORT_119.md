# SYNTHESIS • lot 119 • 18 decembrie 2026

Proiect în lucru. Publicarea rămâne suspendată. Nu există confirmări de planete noi.

## Predicția stabilită înainte de verificare

Am păstrat perioada, epoca, adâncimea și fereastra din lotul 118. În 26 de liste de produse TESS SPOC am găsit 108 curbe de lumină suplimentare pentru 14 dintre cele 20 de ținte. Pentru celelalte șase am verificat încă 36 de liste fără rezultate. Căutarea privește produsele SPOC selectate, nu toate sursele astronomice. Am verificat identitatea, sumele de control FITS și absența suprapunerilor între intervalele suplimentare ale fiecărei ținte. Observațiile provin tot de la TESS.

| Rezultat la momentele fixate | Ținte |
|---|---:|
| Fără evenimente susținute și fără alerte la control | 7 |
| Scăderi la cel puțin o fază de control | 6 |
| Recuperare parțială fără alertă de control | 1 |
| Fără observații suplimentare în selecție | 6 |

TIC 31998451 are o singură scădere susținută în 13 ferestre din trei sectoare. TIC 309618860 are 10 din 401 și 45 la controlul de fază 0,75. Niciuna dintre celelalte 12 ținte cu date nu a prezentat scăderi susținute la faza prezisă. O eroare mică de perioadă poate deplasa faza pe intervale mari. Nerecuperarea nu dovedește inexistența unei planete.

## TIC 309618860 • analiză exploratorie separată

În 11 sectoare suplimentare, căutările individuale au găsit perioade apropiate de 0,564 zile. După examinarea rezultatelor am ajustat perioada pe sectoarele 2–7. Am obținut 0,563731806 zile față de 0,564019509 inițial. La noua epocă și perioadă apar 140 din 401 evenimente susținute, fără alerte în cele trei ferestre de control. Aceasta este o reanaliză a unor date deja inspectate. În fiecare dintre cele 11 sectoare, cea mai bună sinusoidă dintre cele trei frecvențe încercate explică mai multă variație decât profilul dreptunghiular. Comparația este descriptivă, fără penalizarea complexității. Semnalul merită investigat ca variabilitate fotometrică.

În sectorul 3, analiza diferențelor de flux pe 30 de evenimente utilizabile indică un centru la 0,114 pixeli de poziția țintei. Niciun control nu are trei pixeli semnificativi. Localizarea are rezoluție limitată. Interogarea Gaia DR3 în raza de 42 secunde de arc a întors 35 de surse. Sursa 4664095825012140800 este clasificată RR, cu perioada fundamentală 0,615497 zile. Perioadele diferă. Nu am stabilit cauza variației și nu am exclus contaminarea.

## Aplicație și verificări

Codul Android încearcă acum până la trei produse din sectoare suplimentare distincte, dintre maximum cinci observații prioritizate. Descarcă secvențial, cu maximum 18 MiB per produs. Compară antetul, calitatea, coloana de flux și intervalele. Interfața și CSV păstrează rezultatele pe sector, PDF prezintă sinteza. Controlul agregat în aplicație este maximul individual, iar studiul offline raportează totaluri pe fiecare fază. Aplicația nu ajustează automat perioada. Regresia Python, verificările SQLite, catalogul și verificarea internă lot119 au trecut. MultiSector119Test a fost adăugat, dar compilarea și rularea Android nu au fost efectuate. Accesul MAST prin descărcări directe nu verifică serviciul invoke al aplicației.

## Reproducere

În repair_audit/lot119, cu Python și NumPy, rulează python verify.py pentru verificările arhivate. Pentru refacere online într-o copie separată rulează în ordine follow.py, extend.py, additional.py, stats.py, drift.py, trend.py, gaia.py și pixels119.py. Sunt necesare curl, spațiu temporar și serviciile MAST și ESA. Compară amprentele cu arhiva inițială, deoarece listele online se pot schimba. Fișierele FITS noi sunt descărcate în /tmp/t119 și nu sunt incluse integral. summary.json conține rezultatele individuale, iar pixels.json păstrează hărțile de diferență.
