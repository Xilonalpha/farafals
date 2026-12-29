# SINTESYS: verificări pe telefonul fizic

Această listă conține numai ceea ce depinde de telefonul tău.
E folosit **APK-ul de test verificat**, nu o versiune publicată. Nu suprascrie
o instalare din Play Store cu o semnătură incompatibilă și nu dezinstala
aplicația ta dacă nu ai salvat datele. Nu sunt necesare plăți sau acces la telescop.

1. **Camera și senzorii reali.** Deschide camera din modulul cerului, încearcă
   întâi refuzul permisiunii, apoi acord-o. Îndreaptă camera spre un obiect
   în mișcare și confirmă că previzualizarea e live, nu o simulare. Rotește
   telefonul, trimite aplicația în fundal și revino. Dacă testezi orientarea
   cerului afară, acordă separat permisiunea de localizare și verifică dacă
   orientarea reacționează; notează eventualele deplasări observate.
2. **Hunter pe telefonul tău.** Pornește o analiză și așteaptă să apară TIC-ul
   și octeții. În timpul descărcării, întrerupe conexiunea, apoi revino pe
   Wi-Fi sau pe datele mobile pe care le folosești. Verifică dacă activitatea
   se reia fără o nouă apăsare START. Stinge ecranul, revino și apasă STOP.
   Notează dacă notificarea adevărată a telefonului apare și dacă există
   opriri, blocaje, reluări duplicate sau încălzire excesivă. Dacă folosești
   economisirea bateriei, repetă o dată cu setarea ta obișnuită. Un emulator
   poate testa logica procesării, dar nu politicile OEM ale acestui
   telefon sau rețeaua sa mobilă reală.
3. **Salvarea în destinația ta reală.** În XILON Discovery, la **NASA TESS SPOC
   · MAST Data Validation**, folosește produsul public
   `tess2019141104532-s0012-s0012-0000000307210830-00219_dvr.xml`,
   TCE `1`, perioada `3.690641` zile, epoca `1625.6199219440216` BTJD.
   Salvează JSON în **Descărcări** sau în furnizorul pe care-l folosești
   efectiv. Redeschide fișierul în aplicația ta de fișiere și verifică
   TIC `307210830`, TCE `1` și valoarea `2.0070368629055866E-152`.
   Anulează o a doua alegere și verifică să nu apară confirmare falsă de
   salvare. Testul tău verifică furnizorul și aplicația ta de deschidere;
   calculul și integritatea JSON au teste separate.

Dacă raportezi o problemă, ajung modelul telefonului, versiunea Android,
pasul exact și textul erorii. Nu trimite locația exactă sau chei.

**Nu intră în această listă:** compilarea și semnarea AAB, calculele științifice,
cataloagele și FITS, matricea UI/API pe emulator, testele de rețea controlate,
verificarea Play Billing cu un cont de test ori testarea mișcării unei monturi
reale. Ultimele două depind de contul/distribuția Play, respectiv de accesorii,
nu de telefonul tău singur. Nu există obligația de a le încerca acum.
