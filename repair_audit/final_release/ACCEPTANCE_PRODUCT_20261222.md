# Acceptarea produsului SINTESYS – lot final restrâns

Mandatul din 22 decembrie, 11:55 CET. Baza este 74da4de054a572e8e415c03dc8a5442ce2be8130,
exclusiv integration-rc123. Motorul comun Kernel–Astra rămâne neschimbat;
full-grid Astropy nu este activat ca înlocuitor. Nu reluăm cercetările FAP,
nu adăugăm module și nu schimbăm pragurile științifice.

## Defecte active și remedii

- Arhiva Exoplanete: antetul din cardul comun comprima titlul TIC/TOI într-un
  Row concurent cu badge-urile. Titlul și identificatorii folosesc lățimea
  integrală; etichetele de proveniență și dispoziție curg pe linii separate
  la nevoie. Nu reducem fonturile și nu schimbăm datele științifice.
  Filtrul ALL include toate înregistrările, nu exclusiv candidații; eticheta
  se corelează cu semantica sa. Textul CONFIRMAT nu trebuie duplicat fără
  proveniență distinctă. Testele Compose măsoară layoutul pe carduri cu
  lățimi și densități controlate; nu reprezintă, singure, un audit vizual al
  întregii aplicații sau al telefonului.
- Proveniența buildului: versiunea și commitul complet apar în ecranul
  principal și în exporturile științifice. Un checkout modificat sau necunoscut
  nu poate pretinde SHA exact; documentele vechi păstrează proveniența
  analizei originală, diferită de cea a exportatorului. Buildurile destinate
  livrării se compilează după commitul exact, nu din sursă cu modificări locale.
- Istoricul Hunter: [conservare la upgrade și limite ale backupului](HUNTER_HISTORY_UPDATE_20261222.md).
  Niciun rezultat istoric fără proveniență suficientă nu este promovat la
  candidat validat. Nu dezinstala aplicația și nu șterge datele pentru a
  efectua actualizarea. APK-ul debug com.syntesys.debug are date separate;
  doar actualizarea semnată compatibilă a com.syntesys poate verifica
  conservarea pe telefonul existent.

## A1–A7: criteriile existente, fără extinderea domeniului

A1 cere teste și APK/AAB nesemnat din checkoutul exact, inclusiv identitatea
reală; A2 toate rulările CI din același commit; A3 Android și capturi/date
de layout, inclusiv cardurile nou corectate; A4 păstrarea istoricului,
autonomie/STOP/rețea și motorul comun; A5 proveniență, exporturi și
reconcilierea limitelor rămase; A6 și A7 rămân verificările fizice și Play
din [instrucțiunile anterioare](CE_RAMANE_UTILIZATORULUI_RO.md). Rezultatele
de execuție se vor atașa candidatului exact; testele scrise nu sunt declarate
trecute în acest fișier înaintea rulării.

Raportul științific și cele 21 poziții Hunter rămân la
[acceptarea comună](ACCEPTANCE_COMMON_20261222.md). 3/19 planete trec filtrele
numerice față de 2/19 inițial; pe cohorta independentă 2/9 trec repetarea
și morfologia în ambele brațe. Aceasta nu demonstrează completitudine,
confirmarea exoplanetelor sau o rată FAP. FAP proprie rămâne indisponibilă.
Limitările observaționale și de model sunt documentate, nu transformate
în experimente interminabile. Nu semnăm și nu publicăm.

Verificare CI a părintelui 74da4de: [International run 51039169044,
job 157582630023](https://github.com/Xilonalpha/farafals/actions/runs/51039169044/job/157582630023)
a recuperat Exoplanet.eu (4 poziții) și ESO (248 poziții), dar SIMBAD a
rămas indisponibil (Harvard IO_InterruptedIOException, IDIA timeout,
Strasbourg HTTP 404). Unul dintre două teste a eșuat exclusiv din această
cauză; logul selectat este păstrat în CI_74DA4DE_INTERNATIONAL.log.
Nu eliminăm aserțiunea și nu ocolim TLS.

## Revizuirea criteriului științific (22 decembrie, 12:45 CET)

Mandatul ulterior face obligatorie evaluarea științifică a sensibilității,
falsurilor pozitive și FAP înainte de publicare. Candidatul tehnic 2a3dc7a
rămâne conservat. [Dosarul științific în engleză](../planet_hunter/scientific-acceptance-20261222/REPORT.md)
include protocolul predefinit și rezultatele noilor probe reale Kotlin, precum
și controlul injecțiilor artificiale etichetate. Verdictul științific rămâne
NEÎNDEPLINIT; nu activăm FAP, nu semnăm și nu publicăm. Separat, instrumentarea
API31/32 a reprodus trunchierea etichetei de proveniență a cardului la 320dp;
remedierea sursei necesită verificarea CI reală.
