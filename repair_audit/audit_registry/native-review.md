# Preluare Hunter și verificarea surselor cumulative

Baza c417b2ed61daa16ae786174da54049e04dae1281 pe integration-rc123.
[Experimentul cu 14 FITS](../planet_hunter/ADAPTIVE_REVIEW.md) separă
căutarea în A de repetarea în B. Nicio alertă nouă justificată.

Cele patru copii cumulative verificate au trei SHA-256 distincte.

- eda741e97617617718dac025c5072423a725ff94bf8a728cf3ad64807203de0f
- 82c776f92f2fbfd02d1302c64117f38026624ed5d542aaed415fbd627deda42c
- dbb0ddc62c3fa9cee4ba0bb52d691984d590bae58f0d99c9487cdf72a33ce0e3 (două copii)

Ultima copie păstrează grupurile. Referințele ulterioare explicite de la
liniile 57, 74 și 82 permit verificări limitate pentru SCI-139, 254, 155 și
248. Coloana GROUP_ONLY păstrează rezoluția descrierii inițiale. Nu deducem
corespondența din ordinea enumerării. SCI-233 avea deja o verificare parțială.
Din 567 grupate rămân 562 fără verdict. Dintre cele individuale, 454 sunt în
aceeași situație. Cele 79 și 57 de corecții și protecții sunt stările
registrului, fără reverificarea individuală a tuturor justificărilor istorice.

Reproducere pe arborele publicat al ramurii:

    python3 repair_audit/audit_registry/verify-registry.py
    python3 repair_audit/audit_registry/census.py
    bash gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest

Local, Gradle 8.11.1 cu dependențe preîncărcate și Robolectric offline.
O primă compilare în timpul editării a citit testul înainte de recompilarea
motorului. Pe codul consolidat au trecut 696/696 teste JVM în 183 suite XML,
fără omisiuni. Testele Python prin unittest discover pentru residual_replay,
limitations și final_release au trecut 24+2+14, iar test-tess-sector-index.py
și test-tess-target-coverage.py încă 2+4. Verificarea indexului istoric a
numărat 1644081 produse, 574947 TIC, 100 sectoare. Nu indică acoperirea
integrală a misiunii. APK debug 7.1 (71), com.syntesys.debug, minSdk 30,
targetSdk 36, verificat cu aapt. SHA-256 local al APK debug:
1cd6232c349053112161d3f5600f1293e3c373eb610c2cda193daa401577ad75.

Inventarul actual conține 682 fișiere Kotlin. Scanarea statică a 354 fișiere
de producție a extras 18596 linii candidate, nu defecte demonstrate.
check-surfaces.py identifică 149 suprafețe distincte și 7 aliasuri.
check-components.py raportează 6400 poziții × 32 configurații, toate NOT_RUN.
Există traduceri pentru cele 314 chei XML în RO, IT, DE față de baza EN.
Nu este o verificare de lizibilitate sau acoperire a textului dinamic.
Fără /dev/kvm sau emulator local instalat. Instrumentarea este compilată.
Rămân matricea Android, integrările live, comportamentul la memorie redusă,
abonamentele prin Play și [probele fizice](../final_release/PHONE_ONLY_ACCEPTANCE_RO.md).
Nicio semnare de producție sau publicare.
