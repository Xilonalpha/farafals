# SYNTHESIS • lot 123 • 18 decembrie 2026

Publicarea rămâne suspendată. Nu au fost confirmate planete.

## Sensibilitatea la adâncimea tranzitului

Am refolosit aceleași 100 de curbe reale TESS din lotul 122, cu o țintă pe sector. Am verificat amprentele fișierelor și am rulat în Python 300 de injecții trapezoidale după detrending, plus 100 de căutări pe curbele nemodificate. Am păstrat perioadele și epocile injecțiilor din lotul anterior. Fiecare rampă ocupă 10% din durata totală. Profilul este idealizat. Nu reprezintă o planetă observată. Cele 300 de încercări nu sunt observații independente.

Numerele sunt recuperări din 100 pentru fiecare adâncime. Înainte de controale am cerut SDE cel puțin 3, minimum două evenimente, adâncime admisă, perioadă la mai puțin de 1% și epocă în fereastra injectată. După controale am cerut acoperire la toate fazele selectate și zero evenimente la control. Această ultimă regulă e folosită pentru comparație. Aplicația păstrează semnalele cu avertismente.

| Adâncime | Înainte de controale | SDE 3, 3 faze | SDE 3, 7 faze | SDE 4,0560455766475, 3 faze | SDE 4,0560455766475, 7 faze |
|---|---:|---:|---:|---:|---:|
| 500 ppm | 35 | 31 | 28 | 30 | 27 |
| 1500 ppm | 64 | 56 | 52 | 53 | 52 |
| 5000 ppm | 77 | 68 | 65 | 67 | 65 |

La 1500 ppm și trei faze, pragul 3 recuperează aceleași 56 de injecții ca profilul dreptunghiular din lotul 122. La 500 ppm, intervalul binomial orientativ de 95% pentru cele 31 de recuperări este 22,1–41,0%. Datele nu justifică o probabilitate individuală de alarmă falsă.

Nicio curbă originală nu a îndeplinit criteriul de recuperare al injecției ei înainte de adăugarea semnalului. Dintre ratările înainte de controale, în 50/65, 30/36 și 20/23 de cazuri perioada aleasă a fost la mai puțin de 1% de perioada dominantă inițială. Este o asociere. Nu stabilește cauza. Prioritatea următoare este testarea mai multor vârfuri distincte cu o recalibrare a alarmelor. Pragurile și algoritmul Android de detecție rămân neschimbate.

## Export și verificări

Am corectat rotunjirea la șase cifre semnificative în rândurile CSV de tip metric. Valorile finite folosesc o reprezentare care permite recitirea valorii numerice. Tabelul separat Gaia își păstrează formatarea. CSV include și verdictul local, explicația și statutul probabilității de alarmă falsă. PDF are o pagină suplimentară la exporturile FITS cu epocă, perioadă, avertismentul SDE și raportul dintre evenimente și ferestre observate. N/A indică lipsa acoperirii.

Verificările Python pentru export, migrare, catalog, index și controalele lotului 121 au trecut. Am adăugat teste Kotlin. Compilarea, rularea Android și inspecția unui PDF generat pe dispozitiv nu au fost efectuate. Comunicațiile externe rămân parțial verificate.

Din repair_audit/lot123 rulează python analyze.py pentru rezultate, inclusiv intervalele din summary.txt. Pentru refacere cu Python, NumPy, SciPy și curl rulează sweep.py apoi baseline.py. Datele brute se descarcă prin MAST în /tmp/t118. Arhiva păstrează rezultatele și amprentele lotului 122.
