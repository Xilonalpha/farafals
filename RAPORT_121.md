# SYNTHESIS • lot 121 • 18 decembrie 2026

Proiect în lucru. Publicarea rămâne suspendată. Nu există confirmări noi.

## Recuperarea datelor TESS

Motorul poate încerca până la trei produse distincte pentru aceeași țintă atunci când prima descărcare eșuează, depășește 18 MiB sau validarea respinge fișierul. Caută mai întâi prin portal, apoi completează lista cu indexul local. La prima curbă validată se oprește alegerea produsului principal, înainte de căutarea tranzitului. Absența unei detecții nu declanșează selecția altei curbe. Comparația ulterioară cu alte sectoare rămâne o etapă separată. Prima etapă și verificările ulterioare pot necesita până la șase descărcări în total.

Ambele etape folosesc aceeași verificare a identității TIC, a sectorului dacă este specificat, a calității și a numărului de observații valide. Anularea operației se propagă. Interfața și CSV includ motivele respingerilor inițiale când o încercare ulterioară reușește. PDF include numărul lor. Dacă toate eșuează, se întoarce o eroare de date. Indexul nu acoperă toate produsele astronomice.

## Verificare exploratorie pe opt faze

Am refolosit cele 164 de curbe TESS din loturile 119 și 120, pentru 14 dintre cele 20 de ținte din lotul 118. Alte șase nu au produs suplimentar în index. Am reverificat amprentele fișierelor și am păstrat perioada, epoca, durata și adâncimea inițiale. Am analizat ferestre centrate la 0, 1/8, 2/8, 3/8, 4/8, 5/8, 6/8 și 7/8 din perioadă. La cele patru faze analizate anterior toate rezultatele se reproduc.

Șapte ținte au cel puțin o alertă la trei faze de control. La șapte faze de control, numărul crește la nouă. TIC 198009513 și TIC 382101770 au alerte suplimentare, fără evenimente la faza prezisă. TIC 309618860 are 10 evenimente la faza prezisă, 45 la 0,75 și 49 la 0,875. Aceste rezultate folosesc perioada inițială, fără ajustarea exploratorie din lotul 119. Numărul de ferestre acoperite diferă între faze. Alertele pot reflecta deriva fazei, variabilitatea sau zgomotul. Numărul de teste influențează probabilitatea de alertă și nu există o calibrare pentru șapte controale. Aplicația păstrează cele trei faze de control existente.

## Reproducere și limite

În repair_audit/lot121 rulează python verify.py pentru confruntarea rezultatelor arhivate și python phase.py pentru refacerea celor opt faze cu Python, NumPy și curl. eight.json conține perechi de ferestre acoperite și susținute. Fișierul 121090407.fits este o observație reală din sectorul 4. Restul curbelor se descarcă la nevoie.

Au trecut suita offline Python, verificările SQLite, catalogul și indexul TESS. Am introdus teste Kotlin cu transport HTTP controlat și date FITS reale pentru codul 503, întrerupere, sector eronat, răspuns deteriorat și identificator TIC greșit. Aceste teste nu au fost executate. Nu s-au rulat Gradle, dispozitivul Android sau un test integral prin serviciile online ale aplicației.
