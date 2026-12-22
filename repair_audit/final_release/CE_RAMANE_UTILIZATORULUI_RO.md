# SINTESYS – verificările care necesită dispozitivul sau contul proprietarului

Nu publica versiunea și nu introduce cheia de semnare în chat. Aceste verificări
închid doar punctele A6 și A7 din raportul aprobat; nu înlocuiesc A2/A3.

## 1. Telefonul Android – APK de test (nu AAB)

APK-ul debug este un pachet separat, `com.syntesys.debug`. AAB-ul nesemnat
`com.syntesys` nu este pentru instalare prin managerul de fișiere. Nu
dezinstala aplicația din Play și nu șterge datele de cercetare pentru test.
Dacă ai deja o versiune debug cu altă semnătură, Android poate refuza
actualizarea; salvează datele din versiunea de test înainte de orice
dezinstalare. Nu este necesară nicio achiziție.

| Verificare | Pași | Dovadă suficientă |
|---|---|---|
| Cameră AR și senzor fizic | Deschide modulul AR, refuză permisiunea, apoi acord-o. Mișcă telefonul, rotește în peisaj, treci în fundal și revino. | Imaginea se schimbă în timp real; după revenire camera se redeschide fără blocaj. Verifică localizarea separat, numai dacă dorești. Nu activa controlul unei monturi reale. |
| Hunter, reconectare și STOP | START pe o campanie reală, urmărește TIC și octeții. Când descarcă, întrerupe conexiunea, așteaptă și reconectează-te. Stinge ecranul câteva minute; revino și STOP. | Reia fără apăsarea START, progresul sau mesajul de așteptare este real; nu repetă alerta, nu blochează și STOP oprește campania. Notează modelul telefonului, Android, pasul și eroarea exactă dacă apare. |
| Export direct în Descărcări | XILON Discovery → NASA TESS SPOC / MAST Data Validation. Produs public `tess2019141104532-s0012-s0012-0000000307210830-00219_dvr.xml`, TCE 1, P 3.690641 zile, epocă 1625.6199219440216 BTJD. Salvează JSON, redeschide, apoi încearcă o exportare anulată. | TIC 307210830, TCE 1, valoare oficială 2.0070368629055866E-152. Anularea nu afișează succes fals. Nu folosi date sau conturi private. |
| Ergonomie pe telefonul tău | Schimbă limba RO/EN/IT/DE, fontul la 200%, rotește; verifică în special selectorul Cosmology, meniul Advanced Discovery, dialogul cheilor API (fără chei reale), graficul populat din Arhivă și STOP Hunter. | Dacă observi tăiere, suprapunere sau buton blocat, trimite captura fără informații sensibile și traseul exact. Acesta e un control de dispozitiv, nu întregul audit 200.256 combinații. |

Dacă totul funcționează, ajunge un mesaj cu modelul dispozitivului și
rezultatul fiecărei poziții. Nu este necesar să testezi personal formulele,
regresiile FITS, toate matrițele emulatorului sau semnarea automatizată.

## 2. Google Play Console – fără upload înaintea autorizării

1. Deschide [Play Console](https://play.google.com/console/), selectează
   **aplicația existentă SINTESYS, com.syntesys**. În App bundle explorer
   verifică cel mai mare versionCode folosit pe oricare dintre pistele
   existente. Candidatul local are versionCode 71. Dacă Play a folosit deja
   71 sau o valoare mai mare, acesta trebuie crescut înainte de semnarea
   finală; nu schimba pachetul. Spune-mi numai numărul maxim.
2. În App integrity / App signing verifică amprenta SHA-256 a
   **certificatului cheii de încărcare**, nu cheia privată și nu certificatul
   Play de distribuție. Compararea certificatului autorizează identificarea
   cheii existente, nu semnarea. Nu trimite parola, fișierul keystore sau
   cheile API în chat. Semnăm numai după aprobarea ta, după verificările pre-semnare din A2–A6 și confirmarea versiunii/certificatului din A7. Billing pe pista internă se validează separat după aceea.
3. App content → Foreground service permissions: verifică declarația
   `dataSync`. Descrierea trebuie să reflecte Hunter: utilizatorul pornește
   analiza, notificarea indică activitatea, iar STOP oprește descărcarea și
   analiza. Dacă Play cere demonstrație video, înregistrează START,
   descărcarea/progresul real, notificarea în fundal și STOP; nu simula
   activitatea și nu include chei/API sau informații private.
4. App content → Data safety și Privacy policy: verifică ce declară
   versiunea actuală. Cheile sunt salvate local; dacă utilizatorul permite
   IA externă, anumite întrebări, date ale țintei sau conversații recente pot
   fi trimise furnizorilor afișați. Nu declara generic „nu se partajează
   nimic” fără verificarea tuturor traseelor și politicii aplicabile.
   Confirmă că URL-ul politicii este public, funcțional și că descrierea
   magazinului nu promite planete confirmate, FAP proprie sau acoperire
   exhaustivă pe care aplicația nu le demonstrează.
5. După ce accepți semnarea și există un artefact compatibil, testarea
   Google Play Billing se face prin **Internal testing**, folosind un cont
   de test configurat în **License testing**. Verifică vizibilitatea
   abonamentelor, restaurarea, anularea și starea Pro cu metodă de plată
   explicit marcată de test. Dacă apare o plată reală, oprește-te. Nu efectua
   acum un checkout și nu începe producția. Firebase, servicii noi ori
   acces la telescop nu sunt necesare pentru acest test.

Surse oficiale:
- [Actualizarea aplicației și semnarea](https://support.google.com/googleplay/android-developer/answer/9859350)
- [Declarații foreground service](https://support.google.com/googleplay/android-developer/answer/13392821)
- [Data Safety](https://support.google.com/googleplay/android-developer/answer/10787469)
- [Billing – testare cu licență](https://developer.android.com/google/play/billing/test)
- [Testarea internă Play](https://support.google.com/googleplay/android-developer/answer/9845334)

Nicio operație de semnare, încărcare sau publicare nu este efectuată de aceste
instrucțiuni. Criteriul A7 rămâne neconfirmat până la dovezile contului.
