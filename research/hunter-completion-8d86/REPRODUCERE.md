# Reproducerea pe datele de dezvoltare

Lucrați din rădăcina copiei Git a ramurii experimentale. Fixați commitul din care citiți acest document. Folosiți un director gol pentru fiecare ieșire. Nu folosiți identificatori din alte populații. Verificarea de mai jos nu citește un registru de validare.

## Verificarea probelor livrate

Dezarhivați pachetul de dovezi în `observed`. Include cele 54 de rezultate brute, datele factorilor pentru controlul de fază, capturile de pe gazda Android și ambele produse SPOC de dezvoltare din sectorul 98. Cele 12 curbe originale de intrare sunt în Git, identificate în `pairs.txt`. Cele 14 fișiere PRF sunt cele originale din directoarele de cercetare. Se folosesc Python 3.12, NumPy, SciPy și un compilator C++ cu OpenMP. Păstrați aserțiunile Python active. Cu un compilator diferit pot varia ultimele cifre ale rezultatelor în virgulă mobilă.

```bash
set -euo pipefail
export OMP_NUM_THREADS=2 OPENBLAS_NUM_THREADS=1
D=research/hunter-replay-741
N=research/hunter-completion-8d86
(cd observed && sha256sum --quiet -c SHA256SUMS)
sha256sum --quiet -c "$N/INPUTS.sha256"
python3 "$N/check_results.py" observed
mkdir independent
g++ -std=c++17 -O3 -fopenmp -ffp-contract=off -fPIC -shared "$D/fold.cpp" -o independent/fold.so
cp observed/edge-raw.json independent/
mkdir independent/run
ln -s "$PWD/observed/pairs" independent/run/pairs
ln -s "$PWD/observed/android" independent/run/android
python3 "$N/audit_pairs.py" independent independent/run
python3 "$N/android_audit.py" independent independent/run independent/run
python3 "$N/refits.py" independent independent/run >independent/run/REFITS.json
python3 "$N/resume_diff.py" independent/run >independent/run/RESUME.json
python3 "$N/control_screen.py" >independent/run/CONTROL.json
python3 "$N/motion.py" >independent/run/MOTION.json
python3 "$N/strata.py"
for f in PAIRS FACTORIAL ANDROID REFITS RESUME CONTROL MOTION; do
    cmp "$N/$f.json" "independent/run/$f.json"
done
```

O diferență de amprentă cere inspecție. Nu o tratați automat ca echivalență numerică. Pentru runda de pe GitHub cu modelul fizic, jurnalul testului pe date publice conține linia `DEB_STRATA_RESULT`. Comparați valorile JSON cu `DEB-RESULT.json`. Scriptul de verificare recalculează dispersia, eroarea relativă estimată și testul pe jumătăți. Comanda fără argumente din exemplu rulează numai contractele numerice.

## Recompilare opțională a experimentului

Mediul original folosește JDK 21, Linux x86_64, Kotlin și dependențele din [verificarea de bază](../hunter-replay-741/README.md). Definiți `JAVA_HOME`, `K` și `MODULES` ca acolo. Folosiți rezultatul complet al acelei proceduri în `replay-out`, inclusiv biblioteca JNI și `circular.so`. Fișierele anterioare de rezultate nu se suprascriu.

Pentru testele de pe gazda Android, `ANDROID_HOME` indică SDK-ul cu platforma 36, `TRANSFORMS` indică directorul Gradle 8.11.1 cu AAR transformate, iar `ROBO` indică directorul cu `android-all-instrumented-16-robolectric-13921718-i7.jar`. Am folosit Robolectric 4.16.1 cu dependențele deja prezente. Comparați bibliotecile încărcate cu lista ordonată din `observed/HOST.sha256`. Fișierul `runtime` produs de script conține căile locale. Nu este necesară împachetarea Android.

```bash
N=research/hunter-completion-8d86
bash "$N/pairs.sh" replay-out fresh
bash "$N/transfer.sh" replay-out fresh
bash "$N/android-host.sh" replay-out fresh
for tic in 167549764 260371854 279090383 350843855 388104525; do
    bash "$N/android-test.sh" replay-out fresh "$tic"
    export REUSE_TEST_CLASS=1
    if [[ "$tic" != 388104525 ]]; then
        REFERENCE=1 bash "$N/android-test.sh" replay-out fresh "$tic"
    fi
done
python3 "$N/android_audit.py" replay-out fresh fresh
python3 "$N/resume_diff.py" fresh >fresh/RESUME.json
python3 "$N/refits.py" replay-out fresh >fresh/REFITS.json
(
    source research/hunter-completion-8d86/jvm.sh replay-out fresh
    compile -d "$out/pixels.jar" "$N/Pixels.kt"
    "$java" -Xmx1900m -cp "$cp:$out/pixels.jar" com.synthesis.engine.xilon.PixelsKt observed/sector98/lc.fits observed/sector98/tp.fits fresh
    compile -d "$out/clock.jar" "$N/Known.kt"
    "$java" -Xmx1900m -cp "$cp:$out/clock.jar" com.synthesis.engine.xilon.KnownKt fresh observed/sector98/tp.fits
)
```

Interogarea TOI indisponibilă pentru TIC 388104525 este un rezultat incomplet așteptat al testului offline. O altă excepție nu este acceptată în locul acestui rezultat. Fișierele `yield.json` conțin primul răspuns, inclusiv în cazurile în care nu a existat întrerupere. Urmele etapelor și contorii de lucru sunt specifice fiecărei încercări. `resume_diff.py` compară separat restul câmpurilor și toate fișierele de dovezi de pe disc.

## Limitele reproducerii

Referințele externe sunt [MAST](https://archive.stsci.edu/prepds/tess-data-alerts/), [ExoFOP TIC 25155310](https://exofop.ipac.caltech.edu/tess/target.php?id=25155310), [tabelul de efemeride](https://transit-timing.github.io/ephemerides/) și [TEPCat](https://www.astro.keele.ac.uk/jkt/tepcat/planets/WASP-126.html). În `Known.kt`, epoca în BTJD este BJD TDB minus 2457000. Pentru WASP-119 b s-a condiționat comparația pe durata locală. Nu s-au construit răspunsuri fictive la interogările de catalog.

Experimentul se oprește înainte de calibrarea pe date independente. Nu există un prag măsurat pe 10.000 de unități. Etapele C, D și E din [protocol](../../repair_audit/planet_hunter/INDEPENDENT_VALIDATION_PROTOCOL_20261224.md) rămân închise.
