# SINTESYS · continuarea experimentului Hunter din 27 decembrie 2026

**Decizia rămâne păstrarea metodei Kotlin standard.** Pe cele șase gazde de dezvoltare, varianta JNI circulară și Kotlin au recuperat aceleași zece injecții după repetarea în B. Niciuna nu a recuperat astfel injecțiile de 100 sau 250 ppm. Nu avem o comparație la aceeași rată de alarmă falsă. Nu a fost emisă nicio alertă de descoperire.

Am continuat [8d863ab](https://github.com/Xilonalpha/farafals/commit/8d863abc03f70938e1c0f35520f36f41791cb2dd) pe ramura experimentală. Rezultatele anterioare sunt [păstrate separat](../hunter-replay-741/README.md). Pentru coordonarea cu Kernel, am folosit rezultatele de la [741a316](https://github.com/Xilonalpha/farafals/commit/741a316a0643c757568a5393c637f7360fc345cf), protocolul existent, capturile PRF și modelul DEB arhivat. Nu am modificat ramurile lui Kernel sau producția.

[Instrucțiunile de reproducere](REPRODUCERE.md) includ recalcularea din FITS și verificarea reluării. Pachetul privat de audit `SINTESYS_Hunter_transfer_20261227.zip` are 51.305.540 de octeți și SHA-256 `8ca3ad7bafb92dc10a24aee2a7e51dd4daf870302efa532fa22f473b0fe96b95`. Toate cele 1.158 de intrări din manifest au fost verificate. Cele șapte rezultate PAIRS, FACTORIAL, ANDROID, REFITS, RESUME, CONTROL și MOTION au fost reproduse octet cu octet din datele livrate și fișierele originale din Git pe aceeași platformă.

## 1. Persistență, căutare și reconstrucție

[Modificarea experimentală](https://github.com/Xilonalpha/farafals/commit/c782c75ffff49938ebbd36ec51606528b76cfbea) conectează capturarea reluabilă la clasificarea din HunterSurveyRunner. Jurnalul din directorul privat verifică identitatea planului, TIC, biblioteca JNI, bugetul, dimensiunile, legăturile și amprentele fișierelor. Redeschiderea este explicită, pentru un singur scriitor. Copia publicată înaintea actualizării indexului se reconciliază numai dacă sursa originală și destinația corespund aceleiași identități, lungimi și amprente. Indexul de progres nu echivalează cu manifestul terminal.

Am compilat componentele Kotlin ale coordonatorului, lucrătorului, analizei și persistenței pe SDK 36. Am executat metoda reală de clasificare pe Robolectric 4.16.1, API 36, cu JNI x86_64 și transport local al FITS originale. Interfața, notificările, accesul extern și o parte a depozitului aplicației sunt înlocuite în gazda de test. Testul folosește un identificator dedicat, perechi preselectate și activează analiza nativă în această cale experimentală. Nu reprezintă execuția completă a campaniei prin WorkManager pe un dispozitiv. Calea normală de producție nu activează acest test.

| Dovadă | Ce s-a măsurat |
|---|---|
| [Rulări Android](ANDROID.json) | Patru opriri după prima propunere A nativă, patru instanțe noi ale coordonatorului, patru rezultate sub pragul A. Cele două fișiere inițiale pe gazdă au păstrat amprenta și data modificării. |
| [Comparație cu rularea continuă](RESUME.json) | 520/520 fișiere de probe identice. Răspunsurile primului apel și jurnalele încercărilor sunt distincte. Datele științifice ale deciziilor coincid. Testul a verificat schimbarea planului, trunchierea jurnalului, deteriorarea unei intrări și recuperarea unei copii identice. |
| [Reconstrucție](REFITS.json) | 16 grile returnate și 4 păstrate înainte de eroarea de catalog. În total 73.717 perioade și 1.121.140.889 ferestre finite. Eroarea absolută maximă a scorurilor a fost sub 1,51 × 10⁻¹⁷. |
| [Rafinare independentă](refits.py) | 54 de frecvențe și 27.648 de șabloane cu adâncime comună pe cele două jumătăți A. Diferența maximă de câștig a fost 7,28 × 10⁻¹¹. Am verificat 100 de propuneri Kotlin și 48 JNI, inclusiv evenimentele și controalele din B. |

În cazul TIC 388104525, prima solicitare către tabela TOI a NASA a întâlnit un serviciu indisponibil în gazda offline. Cele patru spectre recuperate și verificarea separată a efemeridei nu reprezintă o consultație completă a cataloagelor. TIC 25155310 apare în instantaneul Villanova și a fost păstrat separat. O asociere la nivel de stea nu explică automat evenimentul.

În cele patru clasificări sub prag, politica a omis evaluările standard ulterioare, inclusiv asocierea, analiza spațială și continuarea reziduală. Am păstrat testele armonice și reziduale din lotul anterior. Nu am umplut ramurile neexecutate cu scoruri zero și nu am transformat maximele locale exprimate în unități diferite într-un scor global. Nu s-a testat oprirea sistemului de operare în timpul unei scrieri. Nu există încă statistica terminală completă.

## 2. Admisia controalelor și generatorul nul

[Analiza dependențelor](CONTROL.json) verifică cadențele, pixelii aperturii, detectorul, acoperirea și metadatele din cele 12 FITS. Verifică și patru răspunsuri ExoFOP, interogarea arhivată NASA și două asocieri cu planete cunoscute. Cele șase gazde formează patru componente dacă legăm observațiile simultane pe același CCD și două la nivel de cameră. Nu au existat pixeli de apertură comuni în cele trei comparații pe același CCD. Câte 14.588, 18.275 și 16.618 cadențe sunt comune. Corelațiile liniare mici nu certifică independența extremelor. Nici componentele nu sunt automat unități independente.

[Filtrul de admitere](control_screen.py) cere dovezi distincte pentru proveniența externă, sursă, adevărul nul, acoperire, dependență, rezultatul integral și domeniul comparabil. Acceptă numai criterii documentate. Nu autentifică singur o adjudecare externă. Nicio stea folosită la dezvoltare nu este reciclată. Absența unui rezultat în catalog nu certifică absența unui tranzit.

[Experimentul de transfer](transfer.txt) a aplicat modelul marginal ajustat în A pe cele șase serii B. Din 199 de realizări pentru fiecare gazdă, trei gazde au semnalat atât energie mică, cât și extreme incompatibile cu modelul, iar una energie mare. Două nu au semnalat discrepanțe la aceste verificări. Cele 1.194 de realizări nu se adună la numărul de controale.

[Lotul de referință](../terminal-calibration-criteria-20261225/REFERENCE-QUALIFICATION.md) conține 9.978 de evaluări numerice parțiale și 22 de cazuri incomplete. Cele 4.475 de cazuri cu metadate favorabile sunt incluse în cele 9.978. Chiar și presupunând eligibilitatea tuturor celor 9.978, lipsesc 22 din 10.000. În realitate sunt **zero unități certificate** cu toate condițiile. Aceasta demonstrează insuficiența dovezilor disponibile, fără a demonstra imposibilitatea protocolului în general.

O alternativă de cercetare este estimarea comună a efectelor de detector cu păstrarea timpilor, lacunelor și distribuției asimetrice a reziduurilor, urmată de verificarea extremelor pe blocuri externe adjudecate. [Metoda condițională discutată de Kernel](../terminal-calibration-criteria-20261225/PROSPECTIVE-DESIGN.md) presupune demonstrarea invarianței. Nu am adoptat-o și nu am înlocuit controalele cu simulări.

## 3. FPP și convergența numerică

[Designul depus înainte de test](DEB-DESIGN.md) enumeră toate cele 352 de etichete accesibile de companion și împarte distribuția înclinațiilor în trei intervale cu ponderile lor originale. Am verificat separat masele, funcțiile discontinue, translația logaritmică și suportul nul. [Rularea GitHub](https://github.com/Xilonalpha/farafals/actions/runs/52168772482) a folosit modelul fizic TRICERATOPS fixat și cazul arhivat TIC 103633434. Fiecare braț a primit 32.384 de rânduri, sub vechiul buget de 32.768.

[Rezultatul](DEB-RESULT.json) este negativ. O singură comparație din opt a trecut verificarea între prima jumătate și integrala completă. Dispersia maxim minus minim a logaritmului evidenței între cele patru repetări a fost 12,181 pentru tratamentul istoric și 15,233 când eclipsa secundară nu era observată. Într-o repetare, un singur termen a concentrat 99,94% din pondere. Creșterea acoperirii geometrice nu a înlăturat concentrarea verosimilității. Nu am ales un estimator, nu am calculat FPP și nu există validare pe o populație reprezentativă adjudecată.

## 4. NFPP și imagini independente în timp

[Analiza celor 22 de vecini](MOTION.json) păstrează cele trei aperturi, ambele convenții de coloană și cele 81 de plane subpixel ale fiecărui model PRF. Am propagat condiționat 21 de mișcări Gaia și o mișcare HSOY pentru vecinul 3 din sectorul 20. Pozițiile folosesc ipoteza epocii 2015,5. Reproiectarea la J2000 este o verificare de consistență internă. Am testat centrul și cele 16 combinații de semne ale perturbațiilor de trei ori erorile marginale de poziție și mișcare proprie. Nu sunt intervale de încredere simultane.

În sectorul 20 cu deplasarea de 44 de coloane, contribuția diluată maximă individuală este 0,37861 din adâncimea observată. Eclipsarea simultană totală a celor 11 vecini enumerați ajunge la 0,94310 în scenariile finite testate. O creștere comună de 6,04% a rapoartelor de flux ar consuma marja. Pentru argumentul conservator privind aripile PRF ar trebui demonstrată o fracție comună strict peste 99,9442% captată în fiecare imagine de model. Nu avem această măsurătoare fizică, covarianțele complete sau adjudecări independente pentru fiecare sursă. **22 de cazuri rămân deschise, zero excluderi fizice.**

Separat, [asocierea temporală](KNOWN.json) a recuperat raportul 1 la 1 și acoperirea geometrică a două efemeride publicate, WASP-126 b și WASP-119 b. Pentru a doua durată am folosit condiționat lățimea măsurată local. Testul nu verifică exhaustiv cataloagele. Pentru WASP-126 b, [imaginile din sectorul 98](PIXELS.json) au 41.332 de rânduri și 25.341 utilizabile. Propagarea soluțiilor din sectoarele 2 și 3 nu a produs o imagine diferențială rezolvată. Ajustarea pe același sector a dat 0,244 pixeli față de țintă. Folosind efemerida publicată și durata TEPCat, zece evenimente au dat 0,514 pixeli și 0,703–0,717 la cele patru perturbări ale ceasului. Controlul nu a produs un centroid măsurabil. Este un test de localizare separat de cele 22 de cazuri, fără NFPP atribuită.

## 5. Traversarea fazei zero și testul hibrid

[Experimentul factorial](FACTORIAL.json) schimbă pe rând epoca, durata și adâncimea, menținând cele 32 de experimente istorice. Alertele de control au fost 4 inițial, 8 cu schimbarea exclusivă a epocii, 7 cu durata, 4 cu adâncimea și 9 cu epoca și durata împreună. Toate cele cinci alerte adăugate la faza 0,75 au apărut și pe curba B fără injecție folosind ferestrele noi. Cazurile numerotate de la zero 8 și 10 au păstrat 7 din 7 evenimente, însă controlul pozitiv a redus repetările complete de la 16 la 14. Veto-urile au rămas active.

[Designul prospectiv](DESIGN.md) a fost depus în [276c9db](https://github.com/Xilonalpha/farafals/commit/276c9db783943076b15763dcfda2a98d43fc0bab). [Rezultatele celor 54 de căutări](PAIRS.json) acoperă 182.412 perioade, 1.167.436.800 de ferestre finite și 1.404 verificări JNI. Cele șase serii fără injecții sunt observații de dezvoltare. Celelalte 48 combină două faze și patru adâncimi pe aceleași șase gazde.

| Adâncime | Perioadă și fază în A, fiecare metodă | A și repetare B, Kotlin | JNI istoric | JNI circular |
|---|---:|---:|---:|---:|
| 100 ppm | 0/12 | 0/12 | 0/12 | 0/12 |
| 250 ppm | 5/12 | 0/12 | 0/12 | 0/12 |
| 800 ppm | 6/12 | 4/12 | 2/12 | 4/12 |
| 3.000 ppm | 6/12 | 6/12 | 3/12 | 6/12 |
| Total | 17/48 | 10/48 | 5/48 | 10/48 |

După verificările morfologice A și B rămân 9, 5 și 10. Singurul avantaj al metodei circulare în această comparație este pe TIC 350843855, la 3.000 ppm și faza 0,25. Metodele JNI refolosesc propunerile Kotlin. Aceste criterii diagnostice nu includ toate pragurile de promovare, iar testele la perioadă cunoscută sunt separate. Repetarea unei gazde nu crește numărul de gazde independente. Nu se poate susține un avantaj la rate egale de alarmă falsă.

## 6. Decizia de validare

[Protocolul înghețat](../../repair_audit/planet_hunter/INDEPENDENT_VALIDATION_PROTOCOL_20261224.md) rămâne neschimbat. Condiția A este incompletă din cauza acoperirii parțiale a fluxului Android și a statisticii terminale. Condiția B este incompletă din cauza lipsei controalelor certificate și a problemelor generatorului. Fără acestea nu există un prag măsurat la al 70-lea cel mai mare maxim din 10.000. Limita unilaterală exactă de 97,5% pentru 12.000 acceptă 98 depășiri stricte și respinge 99 la plafonul de 1%. Am verificat aritmetica exclusiv pe date construite. Nu am solicitat deschiderea celor 12.000 de observații sau a celor 290 de ținte finale. Nu am generat APK.
