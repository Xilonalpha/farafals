# SYNTHESIS • lot 122 • calibrare exploratorie

Proiect în lucru. Publicarea este suspendată. Nu au fost confirmate planete.

Am selectat determinist câte un TIC distinct din fiecare sector 1–100, excluzând eșantioanele 108, 116, 118 și cele patru referințe. Am verificat identitatea, sumele FITS și amprentele pentru 100 de produse reale. Am efectuat două căutări BLS complete pe fiecare curbă după detrending, în implementarea Python de referință.

- Control de zgomot prin inversarea aleatorie a semnului pe blocuri de 12 ore. Am reaplicat filtrul numeric pe toate curbele, cu eliminări în 11 cazuri.
- Tranzit artificial dreptunghiular de 1500 ppm cu perioadă între 1,2 și 6 zile. Recuperarea cere o abatere sub 1% la perioadă și centrul în fereastra injectată.
- Selecția cere minimum două evenimente și adâncime admisibilă. Am considerat trecute controalele numai când fiecare fază are cel puțin o fereastră cu minimum două măsurători și niciun eveniment susținut. Fazele sunt multiplii de 1/4 sau 1/8, excluzând faza zero. Pragul superior a fost calculat în lotul 116 și păstrat fix.

| SDE minim | Faze de control | Controale de zgomot trecute din 100 | Injecții recuperate din 100 |
|---|---:|---:|---:|
| 3 | 3 | 23 | 56 |
| 3 | 7 | 19 | 51 |
| 4,0560455766475 | 3 | 7 | 53 |
| 4,0560455766475 | 7 | 6 | 51 |

La pragul 3, înainte de verificarea fazelor, au trecut 30 de controale și au fost recuperate 64 de injecții. Cu trei faze, intervalele binomiale exacte orientative de 95% la pragul superior sunt 2,86–13,89% și 42,76–63,06%. Față de pragul 3, testul exact pe perechi discordante dă p=0,000031 pentru scăderea selecțiilor de zgomot și p=0,25 pentru scăderea recuperărilor. Comparații exploratorii fără ajustare pentru teste multiple. Aceste date nu demonstrează echivalența sensibilității. O singură țintă per sector, zgomotul corelat, semnalele reziduale și injecția idealizată după preprocesare limitează generalizarea. Nu interpreta 7% drept probabilitatea de alarmă falsă a unui candidat.

## Modificări

Am păstrat pragul 3 și cele trei faze. Sub pragul de referință, aplicația semnalează necesitatea verificării și păstrează măsurătorile. Ferestrele fără acoperire suficientă primesc statut separat. CSV indică acoperirea și evenimentele la fiecare fază, iar PDF indică verificarea incompletă. Am adăugat teste Kotlin pentru date lipsă, timpi duplicați și prag. Compilarea și execuția Android rămân neverificate. Revizuirea automată a blocat proba de rețea care includea NOAA Weather, considerând serviciul meteo în afara validării astronomice. Nu raportez rezultate noi pentru acel grup de servicii.

## Reproducere

În repair_audit/lot122 rulează python paired.py pentru statistici și comparații, cu Python, NumPy și SciPy. Pentru refacere într-o copie separată fără results.jsonl, rulează python calibrate.py cu acces MAST și curl, apoi python stats.py --raw. Arhiva include selecția, rezultatele individuale și amprentele. Fișierele FITS noi sunt descărcate în /tmp/t118. Suita Python offline, migrarea SQL, catalogul și verificarea indexului au trecut. După adăugarea avertizării SDE am reluat verificările 98 și 108.
