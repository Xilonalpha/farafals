# SYNTHESIS 7.1 • RC116 • 18 decembrie 2026

Decizie recomandată — testare internă. Nu există confirmări de planete noi. Acest raport actualizează release115/START_AICI.md. Pachetul rămâne com.syntesys, cu versionCode 71 configurabil. Verifică disponibilitatea în Play.

## Eșantion și limite

Am selectat prin ordonare SHA-256 128 de ținte distincte din manifestul TESS SPOC sector 3, excluzând cele 16 din lotul 108 și patru referințe. Am verificat 151 fișiere FITS unice, incluzând observațiile ulterioare. Țintele sunt distincte, dar sectorul comun poate introduce erori corelate. Motorul folosit este implementarea de referință Python din lot108. Testul nu măsoară performanța completă a aplicației Kotlin.

21/128 au trecut filtrul inițial SDE ≥ 3, cel puțin două evenimente și adâncime admisă. Pentru 19 am testat în alt sector aceeași perioadă și epocă, fără ajustări. În fișierele follow, perechile sunt [ferestre acoperite, ferestre susținute] la fazele 0, 0.25, 0.5, 0.75. Din 19, 16 au avut zero evenimente susținute la faza prezisă. TIC 123404783 a avut un eveniment și unul la control. TIC 293268667 a avut 9 față de 11 la faza opusă. TIC 260352702 are recuperări parțiale în sectoarele 2, 4, 31 și zero în 1 și 29. Sectorul 4 apare și în extra.json și se numără o singură dată. TIC 67654520 și 40043415 nu au avut produs în cele șase sectoare căutate. Interogările NASA pscomppars și TOI sunt salvate pentru toate cele 128 de ținte. O absență din catalog nu stabilește noutatea. Lipsesc confirmarea cu un instrument independent și analiza completă a contaminării.

## Calibrare exploratorie

O realizare per stea cu semne aleatoare pe blocuri de 12 ore, cu offset aleator și întreaga căutare a perioadei reluată. Metoda poate păstra semnale reale sau modifica zgomotul corelat. TIC 40799637 a eșuat la validarea curbei transformate, fiind exclus din calibrare. Pe 63 controale de calibrare am luat statistica de ordine 61 din scorurile eligibile, cu zero pentru respingeri. Pe cele 64 controale separate au trecut 13 la pragul original și 2 la pragul strict peste 4,056045576647499. Intervalele binomiale exacte de 95% sunt 11,28–32,23% și 0,38–10,84%, presupunând independență. Aceste intervale sunt orientative. Cele 64 controale folosesc stele diferite de cele 63, dar provin tot din cele 128 observate. Nu interpreta rezultatele ca probabilitate de planetă sau rată de fals pozitiv a verdictului final. Sunt necesare alte sectoare, binare etichetate și teste de sensibilitate cu tranzite injectate înaintea aplicării pragului. Pragul din aplicație rămâne neschimbat.

## Comunicații și Android

network.json cuprinde 26 probe GET din mediul de analiză, inclusiv câte una pentru cele 25 de baze Retrofit literale. 21 au trecut verificarea de structură. retry.json păstrează reîncercările și rutele alternative. NASA DONKI, NOAA Weather, SIMBAD, VizieR și MAST invoke au rămas neverificate. Descărcările MAST și NASA Exoplanet Archive au funcționat separat. Un cod de eroare poate proveni și de la intermediarul de rețea. Nu sunt acoperite toate rutele, autentificarea, achizițiile, serviciile IA și hardware-ul.

În GitHub Actions rulează manual Android science checks pentru API 29 și 35. Acesta verifică lansarea, recrearea activității, citirea unui FITS real, perioada de referință și respingerea unei coruperi. Nu a fost executat aici. Testează separat actualizarea semnată pe telefon și comunicarea reală din Android. Controlul Kotlin verifică acum trei faze, iar mesajul SDE precizează limita statistică.

## Reproducere

Într-o copie separată, din repair_audit/lot116, cu Python, NumPy, SciPy și curl, rulează python stats.py pentru sumar. Pentru reintegrarea datelor rulează pe Linux sample.py, nulls.py, followup.py, extra.py și verify.py în ordine după eliminarea copiilor follow*.json și ps*.json, toi*.json din directorul de reproducere. Fișierele FITS noi sunt descărcate în /tmp/t116. Arhiva include rezultatele și amprentele, nu toate fișierele brute noi. Compară cu amprentele din arhiva originală. network.py și retry.py repetă probele online.
