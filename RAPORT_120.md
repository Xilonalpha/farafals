# SYNTHESIS • lot 120 • 18 decembrie 2026

Proiect în lucru. Publicarea rămâne suspendată. Nicio planetă nouă confirmată.

## Acces la observații

Am integrat un index comprimat de aproximativ 7,4 MiB al produselor SPOC de tip s_lc.fits din listele MAST pentru sectoarele TESS 1–100. Am verificat toate cele 1.644.081 de nume de produse și am numărat 574.947 identificatori TIC distincți. Aceste numere descriu fișiere și identificatori de ținte. Nu reprezintă planete. Indexul nu conține fluxuri simulate și nu permite analiza offline a unor observații nedescărcate.

Căutarea încearcă serviciul MAST invoke. Dacă nu primește suficiente produse, caută exact TIC în index, din care citește doar unul dintre cele 100 de fișiere comprimate. Alege cel mai recent sector indexat pentru o căutare inițială fără rezultat și preferă sectoarele apropiate pentru verificare. Descarcă prin MAST Download și verifică antetul, sectorul pentru produsul indexat, identitatea și calitatea. Această cale alternativă este pentru descoperirea produselor. Nu repară indisponibilitatea serviciului de descărcare și nu garantează validitatea unui produs selectat online. Produsele ulterioare sectorului 100 și alte procesări pot lipsi.

Am verificat prin Python și curl zece descărcări directe, câte una din sectoarele 10, 20, …, 100, cu 191.795 rânduri FITS înainte de filtrare. Am verificat identitatea, sectorul, prezența coloanelor de flux și calitate și sumele de control. Pentru TIC 1025574 am redescărcat și inclus produsul cu aceeași amprentă SHA-256 ca în lotul 118.

## Cele 20 de semnale din lotul 118

Indexul a identificat 56 de observații suplimentare pentru nouă ținte. Cu cele 108 din lotul 119 sunt 164 de curbe din alte sectoare, pentru 14 ținte. Am păstrat perioada, epoca, adâncimea și durata din analiza inițială. Nu am înlocuit perioada cu ajustarea exploratorie din lotul 119.

| Rezultat | Ținte |
|---|---:|
| Alertă la cel puțin o fază de control | 7 |
| Fără evenimente susținute și fără alerte | 6 |
| Recuperare parțială fără alerte | 1 |
| Fără alt produs în index | 6 |

TIC 31998451 are 1 eveniment în 26 de ferestre din șase sectoare. TIC 309618860 rămâne cu 10 în 401, plus 45 la faza 0,75. Observațiile sunt de la același instrument. O predicție nerecuperată poate rezulta și din acumularea erorii perioadei. Niciun rezultat nu stabilește natura planetară sau noutatea.

## Verificări și reproducere

În repair_audit/lot120 rulează python verify.py pentru index și python summarize.py pentru combined.json. Câmpul hits conține numerele de evenimente la fazele 0, 0,25, 0,50 și 0,75 în această ordine. Comparația cu listele sursă se reface cu python verify.py --compare. Pentru liste actualizate folosește un director temporar curat și o copie separată a proiectului. build.py reconstruiește indexul, live.py reia probele directe, extra.py reia analiza cu NumPy. Fișierele FITS suplimentare nu sunt incluse integral. Am păstrat numele, amprentele și rezultatele.

Suita Python, verificările SQLite, catalogul și structura YAML au trecut. Fluxurile GitHub Actions includ verificarea indexului. Am adăugat teste Kotlin pentru selecție, pentru indisponibilitatea portalului cu răspuns HTTP controlat și FITS real și pentru accesul la resurse pe Android. Nu am compilat și nu am rulat testele Android. Ambalarea resurselor și comunicația din aplicație rămân de verificat. Serviciile externe rămase din lotul 117 nu sunt declarate rezolvate.
