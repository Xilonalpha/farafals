# Acceptarea SINTESYS – domeniu funcțional înghețat

Baza verificată: `e352ee943a89c30b3f21a6f3b9f2271eaeca0c41`, ramura
`integration-rc123`. Nicio funcție nouă, nicio extindere a cercetării,
nicio semnare sau publicare în acest mandat.

## Recensământul auditului, fără numărare dublă

Surse: registrul de 1.276 poziții primit, SHA-256
`dbb0ddc62c3fa9cee4ba0bb52d691984d590bae58f0d99c9487cdf72a33ce0e3`,
[registrul indexat](../audit_registry/science-audit.tsv) și
[descrierile grupate](../audit_registry/grouped-intake.md). Versiunea ulterior
disponibilă (1294 poziții, SHA-256
`5e7e2af69cf245eb6a582bd683419bebb54ea56ffe854a432f394e5bb5427478`)
adaugă 18 identificatori după SCI-1276; nu schimbă descrierile individuale
anterioare. Ei sunt tratați în suplimentul acestei acceptări.

| Stare din registru | Identificatori |
|---|---:|
| Corecție verificată, în domeniul testului | 79 |
| Protecție verificată, în domeniul testului | 57 |
| Parțial verificat | 163 |
| Fără verdict | 976 |
| Necesită experiment | 1 |
| Total | 1276 |

Din 1.276 ID, 567 aparțin la **57 descrieri grupate distincte**; cele 709
descrieri individuale sunt toate distincte textual. Organizarea verificărilor
are **766 unități de intakes** (57 + 709), nu 1.276 defecte. Acest număr
elimină repetarea aceleiași descrieri de grup, nu pretinde deduplicarea
semantică a defectelor. Păstrăm fiecare ID în registru pentru trasabilitate.
Numele și descrierile individuale lipsă nu sunt inventate: dintre cele 976
fără verdict, 562 sunt doar grupate și 414 individuale. Cele 684 fișiere
Kotlin urmărite sunt inventariate, nu toate certificate semantic.
Numărul verificărilor nu este un procent de pregătire pentru producție.

## Lista finită de acceptare

Un blocaj de lansare este o funcție existentă care pierde ori prezintă
incorect date, nu respectă o protecție, se blochează, nu poate fi utilizată
în configurația declarată, ori un criteriu obligatoriu de livrare fără
dovadă. O performanță științifică modestă, declarată corect și fără
promovare falsă, nu impune adăugarea altor motoare.

| Poziție | Acceptare necesară | Stare la bază |
|---|---|---|
| A1 | Candidatul exact se compilează, testele existente rămân active; structură AAB nesemnată, com.syntesys, API 30–36, hash | JVM 701/701 și Python 49/49; APK și test APK compilate; AAB al noului candidat trebuie verificat |
| A2 | 11 workflow-uri și toate cele 61 joburi de pe același commit, inclusiv auditul Gaia DR3/DR4 cerut la 23 decembrie; loguri reale, fără eșecuri mascate | Deschis până la trecerea matricei exacte; [inventar complet și dovezi](WORKFLOW_MATRIX_20261223.tsv). Rulările istorice și cele în coadă nu sunt acceptate drept verdict final. |
| A3 | Matricea vizuală și rutele instrumentate fără blocaje, însoțește rezultatele cu capturile originale cu starea de test; verifică font, viewport, limbă și controalele folosite. Nu confunda inventarul cu evaluarea vizuală | Există 149 suprafețe inventariate și 200.256 combinații cerute; numai dovezile reale primesc verdict. Capturile comparative, inclusiv 360dp/RO/200%/peisaj, încă necesare |
| A4 | Hunter: verifică pe traseul existent persistență/rețea/STOP și continuarea FITS, fără a pierde o analiză și fără promisiune de completitudine; candidat diagnostic/semnal cunoscut separat de planetă confirmată; binarele cunoscute respinse înainte de coadă, FAP locală indisponibilă | 12 FITS în [ultimul panel](../planet_hunter/independent-native-a32a2a6/NOTE.md); trei perioade corecte în descoperire, zero validate în B; o binară 40/40 reușește simpla repetare, dar TIC-ul ei este în catalogul EB și exclus de runner. Nu modifica veto-urile și pragurile. Testarea în aplicație rămâne |
| A5 | Integritatea și proveniența traseelor existente (date lipsă, eșecuri de catalog, unități, export, model vs observație), numai remedieri active și regresii, inclusiv suplimentul SCI-1277–1294 | Reevaluare pe subsistem; nu deducem că un ID încă pending reprezintă un defect real ori contrariul |
| A6 | Stabilitatea pe telefon: cameră/senzori reali, Hunter în rețea mobilă și ecran stins, furnizor real de fișiere, memorie și revenire după întrerupere. Urmează [lista pe telefon](PHONE_ONLY_ACCEPTANCE_RO.md); nu solicita plăți și nu conecta o montură reală | Emulatorul nu dovedește senzorii, comportamentul OEM și dispozitivul fizic. Controalele monturii fizice rămân explicit limitate și necertificate |
| A7 | Verificare comercială: Play Billing (test de licență fără debit real), versiunea maximă Play com.syntesys și declarațiile/listarea concordante cu funcțiile existente. Semnarea și publicarea sunt separate și necesită aprobarea proprietarului | În afara dovezii locale; AAB doar nesemnat, nicio publicare |

Condițiile A2/A3/A6/A7 sunt verificări de acceptare, nu motive pentru a
modifica algoritmi fără o eroare observată. Defectele active se adaugă la
A5 numai cu sursa, reproducerea și corecția exactă; îmbunătățirile opționale
rămân în backlog, fără a prelungi artificial mandatul.

## Scope științific conservator

Cele 36 intrări din [Hunter limits](../planet_hunter/HUNTER_LIMIT_REGISTER.tsv)
nu sunt 36 defecte. 4 sunt corectate în domeniul lor, 1 nu este activă,
4 sunt păstrate, 2 sunt limite per felie cu reluare, 3 sunt păstrate până
la validare, 1 păstrează dovezile în review, 10 sunt parțiale și 11 deschise.
Păstrăm scopul actual al promovării și al observațiilor, fără praguri relaxate.
Limitările detectoarelor: adâncime mică, perioade și cadențe insuficient
validate, tranzite suprapuse, sisteme circumbinare, planuri multisector
neexecutate complet. Acestea afectează completitudinea, nu autorizează o
confirmare sau afirmația „acoperire totală”. Produsele și semnalele aflate în
afara domeniului rămân insuficiente/diagnostice. FAP proprie rămâne
indisponibilă; FAP NASA este doar cea a evenimentului arhivat exact asociat.
Roman: metadate și produse de commissioning nu constituie observații de
survey validate. Nu promitem descoperiri, validare planetară universală sau
siguranță mecanică certificată. Nu reluăm cercetările FAP sau trialuri
nelimitate pentru a elimina aceste declarații transparente.

## Suplimentul de 18 constatări (SCI-1277–1294)

Descrierile suplimentare au fost citite din versiunea 1294, fără a altera
numerotarea celor 1276 precedente. Aceste verdicte sunt delimitate de probe.

| SCI | Reconciliere în această versiune | Verdict / probă |
|---|---|---|
| 1277 | `OfficialNeoEphemerisCard.parseOfficialNeoVectors` verifică target, centru geocentric, cadru ICRF, unități KM-S | Protecție existentă; `OfficialNeoEphemerisTest` folosește produs public |
| 1278 | JDTDB și MJD-UTC sunt în trasee separate; niciunul nu este prezentat ca celălalt | Protecție existentă în parser și afișaj |
| 1279 | TDB calendar era verificat numai nonblank; acum data textuală trebuie să coincidă cu ziua numerică solicitată și ora 00:00:00 TDB | Defect corectat, regresie cu zi alterată păstrând JD; control public curent Apophis 22–25 dec 2026, SHA-256 `1b2b9288192398b5e1c0935f3479f25751ccf213f6ac2db802f8eeeb96e59c2a` |
| 1280 | Unghiul ESA la ±90° accepta minute/secunde nenule; acum respinge depășirea polului | Defect corectat, controale modificate negativ și pol exact pozitiv |
| 1281 | Cardul este instantaneu de patru zile, intrarea diferită șterge răspunsul; comanda refresh suplimentară nu este indispensabilă | Îmbunătățire opțională, amânată |
| 1282 | Export include URL, timp de primire și amprentă a textului UTF-8 decodat | Domeniu de proveniență limitat la text; nu pretinde hash al transferului wire |
| 1283 | Clientul global are 30 s connect/read; traseul NEO dedicat are callTimeout 20 s | Verificare per rută necesară doar când este observat blocajul; nu reduce global bugete arbitrar |
| 1284 | Gson DI este lenient, validarea fizică rămâne responsabilitatea parserelor | Risc condițional, nu defect confirmat pe toate API-urile. A5 cere respingerea datelor nevalide |
| 1285 | DI conține migrări Room 7→12 explicit, fără fallback distructiv | Protecție existentă, traseu testat în `RoomMigrationAndHardwareTransportTest` |
| 1286 | Contactul din User-Agent DI nu are dovadă de proprietate în documentația depozitului | Confirmare de identitate necesară înainte de a-l folosi drept contact oficial; nu trimitem e-mailuri și nu inventăm proprietarul |
| 1287 | Butonul activ cere oprire fără protocol fix; textul vechi LX200 este doar intrare în dicționar. Au existat totuși etichete și reticul care prezentau ținta comandată drept axă aliniată fără coordonate fizice verificate | Corecție activă UI: fizic afișează N/A, nu desenează un reticul de poziție, declară starea mecanică neconfirmată; simularea păstrată. Nicio comandă hardware modificată, nicio siguranță mecanică pretinsă. Test static de ramură; validare fizică A6 |
| 1288 | Cuvântul RESCUE PLANET în dialog sugera o confirmare; motorul existent întoarce exclusiv model, flag rocky=false | Butonul și titlul numesc scenariu de diluție în patru limbi; numele implicit nu mai atribuie Gaia. Test static, engine neschimbat |
| 1289 | `TranslationsObservatory` are 4 limbi pentru alias netestat și verificare independentă | Protecție de sursă verificată, UI A3 separat |
| 1290 | `AstrophysicsAiService` citește acceptarea explicită, implicit false | Protecție existentă, nu schimbăm consimțământul |
| 1291 | Observația preciza explicarea salvării imediate: toate 4 `privacy_strings.xml` declară că schimbarea se aplică imediat | Deja explicat în UI; butonul de anulare a cheilor nu revocă independent setarea |
| 1292 | În timpul operației, butonul Cancel era blocat, dar Back/atingerea externă permiteau închiderea și un callback tardiv | Dialogul nu se închide în timpul salvării/ștergerii; câmpurile sunt readOnly numai în acel interval. Test static negativ înainte/pozitiv după; runtime A3 |
| 1293 | Mascarea textului nu selecta tastatura pentru parolă: se risca autocorectarea/sugerarea cheilor | `KeyboardType.Password` și autoCorrect=false inclusiv la afișarea voluntară; test static, politică IME a telefonului A6 |
| 1294 | Titlu/badge în Row, potențială tăiere la font mare | A3, necesită capturi reale; nu declarăm defectul rezolvat din cod |

Sursa calendarului: [JPL Horizons API](https://ssd-api.jpl.nasa.gov/doc/horizons.html).
Sursa opțiunii IME: [documentație Android KeyboardType](https://developer.android.com/reference/kotlin/androidx/compose/ui/text/input/KeyboardType).
Datele modificate din teste sunt exclusiv controale artificiale; nu sunt noi
observații astronomice. Nu schimbăm algoritmii de detecție ai Hunter,
nicio protecție de promovare sau FAP și nici controlul fizic al telescopului.

Verificare independentă a corecțiilor de mai sus: extragerea exactă a celor
două funcții Kotlin de parsare din sursa e352ee9 și din sursa corectată,
compilate cu Kotlin/JVM 2.0.20 și Gson, a acceptat cele două controale
malformate înainte și le-a respins după; ambele versiuni au acceptat
fixture-urile publice originale și declinația de pol exactă. Această verificare
nu execută Compose sau Android. Cele patru regresii Python noi pentru
politicile IME și etichetele de model/poziție fizică eșuează la bază și trec
cu modificările; nu substituie capturile reale sau testarea tastaturii.

## Revizuirea acceptată după 48136a9

[Crosswalk pentru 976 ID inițial pendinte](../audit_registry/frozen-intake/READOUT.md):
șapte familii comune de verificare, descrieri de grup păstrate, fără a da
verdicte automate. Patru ID au primit verificare parțială actuală (SCI-378,
379, 383, 384). Starea actualizată: 79 corecții verificate, 57 protecții
verificate, 167 parțiale, 972 încă fără verdict și 1 necesită experiment.
Aceste 972 sunt rutate, nu închise. Nu sunt numărate ca defecte sau
condiții noi de cercetare doar fiindcă lipsesc verdictul individual.

[Toate cele 21 poziții Hunter deschise/parțiale](../planet_hunter/FROZEN_21_REVIEW.tsv)
au fost revăzute pe sursă și probele deja existente. Două probleme semantice
active corectate: domeniul de index standard este S1–109 (nu S1–100)
și starea incertitudinilor PSCompPars nu este atribuită unui header Exo.MAST.
Niciuna dintre cele 21 limite de sensibilitate/validare/resurse nu este
declarată eliminată fără dovadă. Conservăm protecțiile și declarăm impactul
concret: BLS și grila nu sunt exhaustive; filtrele limitează promovarea;
unele planete de perioadă scurtă, cu tranzite slabe, suprapuse sau
circumbinare rămân neidentificate. Nu reluăm cercetările FAP sau lărgirea
arhitecturii. Pentru SCI-383, patru limbi afișează abateri relative ale
spectrului, nu „descoperire majoră/SNR sigma”. Pragurile existente nu s-au
schimbat. Patru teste statice noi (Hunter și JWST) trec; acestea nu
substituie execuția Android. Limitele de fizică, acoperire și validare din
A4 rămân exprimate, nu mascate.

[Instrucțiunile precise pentru telefon și Google Play Console](CE_RAMANE_UTILIZATORULUI_RO.md)
sunt doar acele verificări care cer dispozitivul sau accesul contului; nu
schimbă cele șapte criterii de acceptare. Nu semnăm sau publicăm automat.
