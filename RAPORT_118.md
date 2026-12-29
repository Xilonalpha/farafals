# SYNTHESIS • lot 118 • proiect în lucru

Publicarea rămâne suspendată. Arhiva continuă lotul 117. Instrucțiunile de lansare din arhivele anterioare nu reprezintă o decizie de lansare.

## Validare pe observații TESS

96 de TIC distincte, câte 16 din sectoarele 1, 2, 4, 29, 30 și 31. Am exclus cele 16 și 128 de ținte din eșantioanele anterioare și patru referințe. Am verificat SHA-256 pentru toate cele 96 de fișiere. Rezultatele provin din motorul Python de referință. Pragul experimental a fost fixat pe lotul 116 și nu a fost ajustat pe acest eșantion.

| Probă | SDE ≥ 3 | SDE ≥ 4,0560455766475 |
|---|---:|---:|
| Selecții pe date observate | 20/96 | 7/96 |
| Controale valide cu semne aleatoare pe intervale de 12 ore | 18/88 | 2/88 |
| Recuperare după injectarea unui tranzit artificial de 1500 ppm | 72/96 | 67/96 |

La opt controale inversarea semnului a produs valori peste limita +0,25. În analiza suplimentară am reaplicat filtrul numeric pe aceste opt curbe. Totalurile devin 19/96 și 2/96. Nu sunt estimări ale probabilității ca un anumit semnal să fie fals. Inversarea semnelor poate păstra structuri periodice. Injecțiile folosesc un profil dreptunghiular după eliminarea tendinței, cu perioade între 1,2 și 6 zile. Recuperarea cere perioada la mai puțin de 1%, epoca în fereastra tranzitului, cel puțin două evenimente și adâncime admisă. Pragul din aplicație a rămas 3.

Pentru cele 20 de selecții am evaluat fazele 0,25, 0,50 și 0,75 în același sector. Niciuna nu a produs evenimente de control susținute. Interogările NASA după TIC în toi și pscomppars au întors liste goale. Aceste rezultate nu stabilesc noutatea sau originea planetară. Lipsesc verificarea în sectoare independente pentru aceste semnale, analiza contaminării și confirmarea externă.

## Corecții în cod

Interfața, verificarea fotometrică, analiza pixelilor și exporturile PDF și CSV folosesc hasUsableTransit. Se verifică antetul, calitatea, repetarea evenimentelor și limitele numerice. Raportul de verificare trebuie să indice același URI FITS la export. CSV identifică versiunea Gaia din datele disponibile. Ambele sectoare folosesc maximul numărului de evenimente dintre cele trei faze de control. Am adăugat TransitEvidence118Test. Testele Kotlin și Android nu au fost executate. Suita Python verify108.sh a trecut, iar verificarea statică a exportului a fost repetată după ultimele modificări. Testele SQL și de catalog 115 au trecut.

## Reproducere

În repair_audit/lot118 rulează python stats.py pentru sinteza existentă. Fișierul survey.jsonl conține pentru fiecare probă perioada, SDE, evenimentele susținute și cele două decizii. controls.json conține TIC și ferestrele de control. catalog.json păstrează interogările. Cu Python și NumPy pe Linux rulează hashes.py pentru descărcarea în /tmp/t118 și verificarea fișierelor brute, apoi controls.py și sensitivity.py. Pentru recalculare integrală rulează survey.py într-o copie fără survey.jsonl, păstrând names.json. match.py reia consultarea NASA. Arhiva include rezultatele și amprentele acestor observații, fără cele 96 de fișiere FITS brute.
