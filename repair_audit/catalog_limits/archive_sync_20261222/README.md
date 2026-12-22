# Regresie ARCHIVE-SYNC-20261222 — Arhiva Exoplanete

Verdict: corecții software pentru progres, retry și redeschidere; confirmarea pe telefonul utilizatorului rămâne necesară. Nu s-au modificat Hunter, main sau datele anterioare.

## Cauze verificate
- ExoplanetScreen / ExoplanetViewModel: SYNC era dezactivat în timpul refresh-ului serial; auto-refresh nu era reflectat în indicatorul PullToRefresh. Fără o generație publicată, interfața afișa doar populația locală. Nu s-a demonstrat din captura telefonului dacă blocajul a fost o cerere HTTP, întrerupere sau eșec de stocare.
- Versiunile istorice d87a5d8/cca340c foloseau nasa_archive_v1.json. Schimbarea ccc4e2f (v2) a corectat identitatea textuală TOI și asocierea orbitală; 6209d23 (v3) a corectat temperatura obiectelor imagistice și HZ. Copierea oarbă a generațiilor vechi ar reintroduce valori/proveniențe invalide. Fișierele v1/v2 sunt păstrate nemodificate, semnalate ca necesită resync; nu se fac conversii inventate. Niciun clear data.
- NasaArchiveDiskSnapshot: un antet citibil nu înseamnă snapshot integral valid; selecția anterioară putea indica un snapshot nou corupt în locul unuia anterior verificabil. Verificarea streaming și alegerea deterministă în caz de timestamp egal folosesc aceeași generație la indexare și consum. Reluarea merge-ului compară cu generația verificată, nu simplul antet.
- NasaArchiveCatalogIngest / repository: retry pe cerere TAP idempotentă, maxim trei încercări, backoff 500/1000 ms, numai erori temporare I/O, HTTP 408/429/5xx; anularea și erorile permanente nu sunt mascate. Mesaj cu tabel, fază, tip/cod HTTP și încercare; fără URL/secret/corp răspuns. Timeoutul existent de citire este 30 s per cerere, nu durata întregului import.
- Nu este un plafon la 16: sunt rândurile locale rămase când nu există import verificat. UI afișează faza reală, rândurile primite/numărate, tabelele verificate și reîncercarea după eroare; generația validă este publicată numai complet.

## Date actuale, verificare 2026-12-22 UTC
NASA TAP a returnat PSCompPars 6.488 / 13 pagini, TOI 8.183 / 17, cumulative KOI 9.564 / 20. Total 24.235 rânduri brute, 50 pagini. Numărătorile înainte/după și ordinea cheilor textuale strict crescătoare coincid. 170,71 s suma duratelor înregistrate ale paginilor; tabelele au fost interogate paralel în acest test, aplicația le procesează serial. Durata reală pe telefon depinde de rețea și stocare.
Motorul Android Kotlin efectiv a reprodus importul cu răspunsurile JSON originale capturate, în Room/Robolectric: 15.252 înregistrări NASA reconciliate, 42.605.550 octeți în snapshot (dimensiunea poate varia cu timestampul), prima PS:11 com b, ultima KOI:K08297.01. Redeschidere la rece cu bugetul de materializare RAM zero, verificare metadate/număr sursă, pagini capăt, index mixt. Fișierele publice sunt înregistrate cu SHA-256; transportul replay este determinist, nu se pretinde că dispozitivul fizic a efectuat apelurile. Rânduri brute ≠ planete confirmate distincte ≠ total reconciliat.

## Referințe oficiale
- NASA TAP: https://exoplanetarchive.ipac.caltech.edu/docs/TAP/usingTAP.html
- NASA PSCompPars: https://exoplanetarchive.ipac.caltech.edu/docs/planetarysystems_about.html
- Android Room: https://developer.android.com/training/data-storage/room
- Room migration: https://developer.android.com/training/data-storage/room/migrating-db-versions
- Android persistent offline data: https://developer.android.com/topic/architecture/data-layer/offline-first

## Reproducere
Într-un checkout de test curat cu Android SDK configurat, pune răspunsurile originale din pachetul de dovezi în raw/, verifică `sha256sum -c RAW_SHA256SUMS.txt`. Apoi copiază temporar ArchiveLivePopulationReplayTest.kt.in în app/src/test/java/com/synthesis/ArchiveLivePopulationReplayTest.kt și setează NASA_ARCHIVE_REAL_PAGES la calea absolută către raw/. Rulează `./gradlew :app:testDebugUnitTest --tests com.synthesis.ArchiveLivePopulationReplayTest` (Robolectric API 36). Nu lăsa testul dependent de fixture extern în suita implicită; testele de regresie locale permanente sunt incluse separat. Replay-tap.py permite o nouă captură, nu garantează același inventar la altă dată; așteptările testului trebuie comparate cu noul manifest. Nu executa captură peste dovezile originale.

## Regresii executate
59/59 teste (9 suite, inclusiv 12 teste Room/transport), zero eșecuri sau teste omise. Reproducerea completă a răspunsurilor reale a trecut a doua oară după corecția generațiilor corupte. `compileDebugAndroidTestKotlin` a trecut; testul interactiv nou a fost compilat, nu executat pe emulator/telefon. Vezi TEST_RECEIPTS.tsv. Nu s-a schimbat schema Room sau șters vreun cache istoric. Testarea upgrade-ului pe telefonul utilizatorului rămâne necesară.
