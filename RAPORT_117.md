# SYNTHESIS 7.1 RC117 • 18 decembrie 2026

Versiune cumulativă pentru testare internă, com.syntesys. Local, toate cele 822 de intrări ale arhivei RC116 au coincis cu fișierele extrase. Nu s-a verificat sincronizarea cu un depozit extern. Folosește RC117 pentru continuare.

## Sensibilitate

Am folosit aceleași 128 curbe TESS din RC116. Pe fiecare am injectat separat patru tranzite periodice artificiale de formă dreptunghiulară, după corecția tendinței, cu aceeași perioadă și epocă pentru cele patru adâncimi. Perioadele au fost trase între 1,2 și 6 zile. Recuperarea cere o abatere relativă sub 1%, epoca în jumătatea duratei injectate față de centrul cel mai apropiat, două evenimente susținute și adâncime admisă. Rezultatele sunt ale implementării de referință Python.

| Adâncime ppm | SDE ≥ 3 | SDE ≥ 4,0560455766475 |
|---|---:|---:|
| 500 | 66/128 | 61/128 |
| 1500 | 101/128 | 88/128 |
| 5000 | 115/128 | 108/128 |
| 10000 | 120/128 | 114/128 |
| Total | 402/512 | 371/512 |

Pragul existent rămâne activ. În RC116 pragul superior a redus trecerile pe controale de la 13 la 2 din 64. Aici pierde 31 de recuperări. Aceste măsurători sunt corelate între adâncimi, pe un singur sector, după procesare, cu un profil idealizat. Nu reprezintă o rată universală de detecție, o probabilitate individuală de alarmă falsă sau o validare Android.

## TIC 260352702

Am căutat independent maximul BLS în fiecare sector. În sectoarele 2, 3, 4, 29 și 31, perioada este între 1,0008 și 1,0038 zile. În sectorul 1 este 2,00796 zile. În primele cinci menționate o sinusoidă la frecvența selectată sau la dublul ei explică mai multă variație decât profilul dreptunghiular, după metrica din target.py. Este o avertizare privind variabilitatea, fără identificarea cauzei. Observațiile provin de la același instrument. Nu există o confirmare independentă.

## Servicii

Am modificat SourceOrchestrator și am adăugat HealthPayload și HealthPayloadTest. Verificarea urmărește forma răspunsului, inclusiv listele valide goale de alerte și erorile JSON. Șase probe separate prin curl au trecut pentru ExoMAST TCE, JPL Horizons, JPL CAD, Open-Meteo Marine, Crossref și NASA NEO. Cheia publică DEMO_KEY a fost folosită numai la probă. Au eșuat MAST invoke 404, SIMBAD 404, VizieR 503, DONKI CCMC 503 și NOAA Weather 403. Rezultatele sunt specifice rețelei de test. NEO și DONKI sunt rute diferite, la fel și ExoMAST și MAST invoke.

## Reproducere și lansare

Din repair_audit/lot117 rulează python summary.py pentru totaluri. Pentru recalculare pe Linux descarcă întâi fișierele conform RAPORT_116.md în /tmp/t116, apoi rulează injections.py și target.py cu NumPy. probe.py și direct.py necesită rețea. Arhiva păstrează rezultatele și scripturile. Testele Android au rămas neexecutate. Rulează Android science checks și testarea actualizării conform RAPORT_116.md și release115/START_AICI.md. Nu s-a publicat și nu s-a semnat nimic.
