# SYNTHESIS 7.1 • candidat pentru actualizare

1. Verifică în Play Console aplicația com.syntesys și codul maxim din toate canalele. Folosește 71 doar dacă este disponibil și mai mare. Namespace-ul Kotlin com.synthesis rămâne separat.
2. Publică după revizuire privacy.html ca index.html la https://xilonalpha.github.io/SYNTHESISprivancy/ și verifică pagina fără autentificare. Actualizează declarațiile despre siguranța datelor, publicitate, locație, cameră, abonamente și transferuri IA conform configurației livrate.
3. În GitHub Actions pe o ramură de încredere rulează manual Prepare Play AAB. Configurează în Secrets cheia de upload existentă RELEASE_KEYSTORE_BASE64 și RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD. Nu pune cheia în depozit. Compară amprenta din jurnal cu certificatul de upload din Play Console. Fluxul produce un artefact, fără publicare.
4. Alternativ, local cu JDK 17 și SDK 36, setează RELEASE_STORE_FILE la calea absolută a cheii și aceleași trei variabile pentru autentificare. Rulează din rădăcină cu codul ales

    bash ./gradlew -PplayVersionCode=71 :app:testDebugUnitTest :app:lintRelease :app:bundleRelease

5. Oprește lansarea dacă apar erori la teste, lint, semnare sau verificările Play inclusiv compatibilitatea cu pagini de 16 KB. Testează prin canal intern peste versiunea publică fără dezinstalare. Verifică investigații, observații și export PDF înainte și după. Verifică și o instalare curată, permisiuni refuzate, lipsa rețelei și revenirea online. Verifică IA dezactivată implicit, activare și retragere. Testează achiziția și restaurarea synthesis_pro_monthly_499 și synthesis_pro_yearly_3999 cu un cont de test.
6. Verifică pe telefon că TIC 150428135 distinge planetele sistemului, că indisponibilitatea unui catalog nu dovedește noutatea și că datele FITS fără identificare sau calitate nu produc confirmări. Abia apoi trimite actualizarea la examinare.

## Limite

Testele Python din repair_audit/verify108.sh folosesc observații arhivate. Cele 16 ținte și cele 4 semnale inițiale nu stabilesc rata falselor pozitive. Scripturile lot115 verifică migrarea SQL pe scheme reconstruite, identificatorii, statutul și perioadele a opt intrări statice. Alte proprietăți, inclusiv razele și temperaturile, pot proveni din alte studii și nu au fost uniformizate. Nu s-au rulat Gradle, instalarea sau Play Billing în acest lot. Rapoartele anterioare descriu versiunile de atunci.
