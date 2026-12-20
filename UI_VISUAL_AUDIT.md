# SINTESYS – Audit vizual UI

Baza pentru „înainte”: `883a64ff8085d9693490644bfa1dcf59f64856e0`. Toate modificările auditului sunt limitate la `integration-rc123`. Designul, culorile de marcă, sursele și motoarele științifice rămân neschimbate.

## Probleme și intervenții

| Suprafață | Defect observat în revizie | Intervenție și verificare |
|---|---|---|
| Home, departamente | Butonul flotant putea ocupa zona selectorului Cosmologie pe ecran compact. | Separarea geometrică dintre buton și suprafața derulabilă. Testul verifică intersecția dreptunghiurilor și selectarea efectivă prin gest tactil. |
| Home, catalog | Titlurile erau tăiate la o linie, alături de badge; descrierile lungi erau trunchiate. | Titlurile și descrierile se pot înfășura. Catalogul are etichete și căutare în cele patru limbi disponibile. |
| Agent autonom | Rânduri fixe cu multe controale și etichete lungi. | Controalele se așază pe mai multe rânduri la nevoie; titlu accesibil. Fără modificări la programare, descărcări sau calcule. |
| Unde gravitaționale | Controalele strânse și graficul greu de interpretat la lățime mică. | Rânduri adaptive, axe și unități în panoul de semnal, descriere pentru cititorul de ecran. Graficul nu este detector de evenimente. |
| Efemeride NASA/ESA | Intrări și componente vectoriale pot fi tăiate pe o singură linie. | Control pe lățimea disponibilă și componente separate la lățime îngustă. Valorile și unitățile sursă nu sunt schimbate. |
| TTV, JWST, GWOSC, efemeride, Hunter | Stări și explicații noi nu erau disponibile în toate limbile. | 191 de intrări noi de traducere în EN/RO/IT/DE, inclusiv șabloane pentru mesaje cu valori interpolate. Numele de obiecte, semnalele și valorile sursă rămân distincte de traducerile UI. |

## Dovezi din emulatoare

Workflow: [SINTESYS Visual Audit](https://github.com/Xilonalpha/farafals/actions/workflows/rc123-visual-audit.yml). Un job pe fiecare dintre lățimile 320, 360, 393, 412, 480 și 600 dp, plus 320 dp la 150% font. Fiecare compară baza Git cu codul candidat pe același emulator. Capturile PNG provin din `UiAutomation.takeScreenshot()`; fiecare pachet conține versiunea, dimensiunea, scara de font, verdictul brut, rapoartele JUnit și logul de copiere. Baseline poate eșua și rămâne ca dovadă; erorile candidatului nu sunt ignorate. O captură confirmă doar starea afișată în acel fișier. Nu se consideră prezentă până când artefactul a fost produs efectiv.

## Limite de acoperire

Inventarul de mai jos este din surse, separat de ce a fost atins pe emulator. Capturile unui ecran de intrare și ale unui dialog gol nu atestă fiecare subecran, stare, rezultat live, tastatură, dialog de permisiune sau periferic. Fluxurile detaliilor de investigație, integrările hardware, toate stările rare și toate textele moștenite necesită cazuri suplimentare. Nu tratăm succesul la compilare drept dovadă a inspecției vizuale exhaustive.

---

# Inventar de audit din surse
Reference branch HEAD returned by connector at audit start `883a64ff8085d9693490644bfa1dcf59f64856e0`. This is source inventory only, not screenshot verification. MainActivity is sole manifest launch activity, uses enableEdgeToEdge and app-local locale selection.

## Routes (19)
```text
home
pro_upgrade
new_investigation
investigation/{investigationId}
evidence_graph/{investigationId}
anomalies/{investigationId}
hypotheses/{investigationId}
discoveries/{investigationId}
exoplanets
exoplanet_dashboard
xilon_discovery?tic={tic}
xilon_discovery
deep_hunt
advanced_lab?tab={tab}
advanced_lab
terra_frontier
research_archive
tic_167418703
tic_141913165
```
Two pairs are alternate entry routes, not distinct UI designs: XILON with/without TIC and Advanced with/without tab. Deep Hunt and Advanced use entitlement gates; explicit free Advanced tabs bypass gate, locked route body and Pro screen reuse LockScreenPaywall. Test eligible, trial, and locked independently. Investigation subroutes need deterministic seeded `investigationId`; don't treat empty detail as coverage of seeded content.

## Locales
`res/xml/locales_config.xml`: en, ro, it, de. `AppLanguageManager` System option resolves to one of these, unsupported language falls back en. UI picker reachable Home language button; verify all four independently and System under unsupported locale. `supportsRtl=true` is not an implemented RTL translation.

## Source-backed subsurfaces and existing selectors

### HomeScreen
- `LanguagePickerDialog(`
- `ApiKeysSettingsDialog(`
- `modifier = Modifier.testTag("top_language_button")`
- `modifier = Modifier.testTag("top_refresh_button")`
- `modifier = Modifier.testTag("top_api_keys_settings_button")`
- `modifier = Modifier.testTag("top_new_investigation")`
- `modifier = Modifier.testTag("home_nav_exoplanets"),`
- `modifier = Modifier.testTag("home_nav_research"),`
- `modifier = Modifier.testTag("fab_new_investigation")`
- `.testTag("home_content"),`
- `item(key = "home_department_selector") {`
- `modifier = Modifier.fillMaxWidth().selectableGroup().testTag("home_departments")`
- `).testTag("home_department_${dept.name}")`
- `modifier = Modifier.fillMaxWidth().testTag("home_module_search")`
- `item(key = "home_modules_empty") {`
- `TextButton(onClick = { searchQuery = ""; selectedDepartment = ScientificDepartment.EXOPLANETS }, modifier = Modifier.testTag("home_module_search_reset")) {`
- `.testTag("executive_mission_control_card"),`
- `modifier = Modifier.testTag("sync_now_button")`
- `.testTag("catalog_item_${module.id}"),`
- `.testTag("home_pro_status_card")`

### ExoplanetScreen
- `IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("exoplanet_back")) {`
- `IconButton(onClick = onViewDashboard, modifier = Modifier.testTag("exoplanet_dashboard")) {`
- `modifier = Modifier.testTag("refresh_archive_button")`
- `modifier = Modifier.testTag("archive_fetch_scope")`
- `modifier = Modifier.minimumInteractiveComponentSize().testTag("trigger_ephemeris_sync_button")`
- `.testTag("pull_to_refresh_box")`
- `.testTag("pull_to_refresh_indicator"),`

### ExoplanetDashboardScreen
- `IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("exoplanet_dashboard_back")) {`

### NewInvestigationScreen
- `IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("new_investigation_back")) {`
- `modifier = Modifier.fillMaxWidth().testTag("investigation_title"),`
- `modifier = Modifier.fillMaxWidth().weight(1f).testTag("investigation_query"),`
- `modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("investigation_submit"),`

### InvestigationDetailScreen


### EvidenceGraphScreen


### AnomaliesScreen


### HypothesesScreen


### DiscoveriesScreen


### DeepHuntScreen
- `DeepHuntTab.MONO_TRANSITS -> MonoTransitsView(`
- `DeepHuntTab.TESS_SURVEY_SCOUT -> TessSurveyScoutView(`
- `DeepHuntTab.TTV_INVERSION -> TtvInversionView(ttvSystems)`
- `DeepHuntTab.ATMOSPHERIC_TSM -> AtmosphericTsmEnhancedView(`
- `DeepHuntTab.NEGLECTED_JEWELS -> NeglectedJewelsView(neglectedJewels)`
- `TessSurveyCriteriaDialog(`
- `SingleTransitSolverDialog(`
- `AtmosphericTsmSimulatorDialog(`
- `private fun SingleTransitSolverDialog(`
- `AlertDialog(`
- `fun TessSurveyCriteriaDialog(`

### AdvancedDiscoveryScreen
- `AlertDialog(`
- `modifier = Modifier.testTag("grant_gps_notif_button")`
- `modifier = Modifier.testTag("use_estimated_coords_button")`
- `modifier = Modifier.testTag("gps_transit_alert_dialog")`
- `modifier = Modifier.testTag("advanced_modules_open"),`
- `AdvancedTab.EXTRATERRESTRIAL_LIFE -> ExtraterrestrialLifeView(`
- `AdvancedTab.TECHNOSIGNATURES -> AstrobiologyView(`
- `AdvancedTab.FALSE_POSITIVE_RESCUE -> FalsePositiveRescueView(`
- `AdvancedTab.HARMONIC_STITCHER -> HarmonicStitcherView(harmonicStitches, viewModel.harmonicStatus.collectAsState().value, viewModel::scanHarmonicTarget)`
- `AdvancedTab.CLIMATE_SIMULATOR -> ClimateSimulatorView(`
- `AdvancedTab.SKY_RADAR -> SkyRadarView(`
- `AdvancedTab.MAST_BATCH -> MastBatchProcessingView(`
- `AdvancedTab.MAST_SYNC -> MastSyncView(`
- `AdvancedTab.TELESCOPE_VISION -> TelescopeCameraVisionView(`
- `AdvancedTab.TELESCOPE_CONTROL -> TelescopeControlView(`
- `AdvancedTab.LIVE_PHOTOMETRY -> LivePhotometryView(`
- `AdvancedTab.SMART_SCOPE -> SmartScopeView(`
- `AdvancedTab.PLATO_ASTEROSEISMOLOGY -> PlatoAsteroseismologyView(`
- `AdvancedTab.JWST_SPECTROSCOPY -> JwstTransmissionSpectroscopyView(`
- `AdvancedTab.ROMAN_MICROLENSING -> RomanMicrolensingView(`
- `AdvancedTab.EXOMOON_OCEANS -> ExomoonTidalOceanView(`
- `AdvancedTab.SPACE_WEATHER -> SpaceWeatherMagnetosphereView(`
- `CustomDeblendDialog(`
- `AllModulesCatalogDialog(`
- `private fun CustomDeblendDialog(`
- `fun AllModulesCatalogDialog(`
- `modifier = Modifier.testTag("advanced_modules_count").padding(horizontal = 6.dp, vertical = 2.dp),`
- `.testTag("advanced_modules_list"),`
- `modifier = Modifier.fillMaxWidth().testTag("advanced_module_${tab.name}")`

### SynthesizedResearchScreen
- `IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("back_button")) {`
- `modifier = Modifier.testTag("add_research_button")`
- `modifier = Modifier.testTag("refresh_seed_button")`
- `modifier = Modifier.testTag("fab_add_research")`
- `.testTag("search_field")`
- `modifier = Modifier.testTag("research_favorites"),`
- `modifier = Modifier.testTag("research_reset_filters")`
- `SynthesizedDetailDialog(`
- `AddSynthesizedResearchDialog(`
- `AlertDialog(`
- `.testTag("research_card_${entity.id}"),`
- `fun SynthesizedDetailDialog(`
- `fun AddSynthesizedResearchDialog(`

### billing/LockScreenPaywall
- `.testTag("lock_screen_paywall")`
- `.testTag("paywall_close_button")`
- `.testTag("btn_subscribe_yearly")`
- `.testTag("btn_subscribe_monthly")`
- `.testTag("btn_reload_play_offers")`
- `.testTag("btn_continue_free")`
- `.testTag("btn_restore_purchases")`

### xilon/XilonDiscoveryScreen
- `AiModelConfigDialog(`
- `com.synthesis.ui.components.ApiKeysSettingsDialog(`
- `Trl9FlightReadinessDialog(`
- `AiFullscreenChatDialog(`
- `ExoFopExportPreviewDialog(`
- `modifier = Modifier.testTag("xilon_back_button")`
- `modifier = Modifier.testTag("xilon_trl9_button")`
- `modifier = Modifier.testTag("xilon_ai_model_button")`
- `modifier = Modifier.testTag("xilon_refresh_button")`
- `.testTag("xilon_content"),`
- `item(key = "official_spoc_dv") { OfficialSpocDvCard() }`
- `item(key = "autonomous_planet_hunter") { AutonomousPlanetHunterCard() }`
- `.testTag("xilon_tic_input"),`
- `.testTag("xilon_scan_button")`
- `.testTag("tab_pure_tic"),`
- `.testTag("tab_nasa_curated"),`
- `.testTag("tab_transit_planner"),`
- `modifier = Modifier.fillMaxWidth().testTag("xilon_scan_error"),`
- `.testTag("pure_tic_card_${cand.ticId}"),`
- `.testTag("curated_target_card_${target.ticId}"),`
- `.testTag("xilon_verdict_card"),`

### terra/TerraFrontierScreen
- `IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("terra_back")) {`
- `IconButton(onClick = { viewModel.refreshData() }, modifier = Modifier.testTag("terra_header_refresh")) {`
- `.testTag("terra_content"),`
- `item(key = "official_neo_monitor") { OfficialNearEarthObjectsCard() }`
- `item(key = "official_neo_ephemerides") { OfficialNeoEphemerisCard() }`
- `item(key = "official_gravitational_waves") { OfficialGravitationalWaveCard() }`
- `modifier = Modifier.testTag("terra_usgs_headline"),`
- `item(key = "terra_tab_selector") {`
- `modifier = Modifier.testTag("terra_tab_pipeline"),`
- `modifier = Modifier.testTag("terra_tab_antarctica"),`
- `modifier = Modifier.testTag("terra_tab_myths"),`
- `modifier = Modifier.testTag("terra_tab_hadal"),`
- `modifier = Modifier.testTag("terra_tab_mantle"),`
- `item(key = "terra_myth_domains") {`
- `.horizontalScroll(rememberScrollState()).testTag("terra_domains"),`
- `modifier = Modifier.testTag("terra_domain_${domain.name}"),`
- `item(key = "terra_trench_selector") {`
- `.selectableGroup().testTag("terra_trench_controls"),`
- `modifier = Modifier.selectable(selected = isSelected, onClick = { viewModel.selectTrench(trench) }).testTag("terra_trench_$index")`
- `Column(modifier = Modifier.padding(10.dp).testTag("terra_marine_data")) {`
- `modifier = Modifier.testTag("terra_mantle_scenario_slider"),`
- `modifier = Modifier.testTag("terra_saa_year_slider"),`

## Deterministic capture plan
Use actual navigational click for launcher/home; use injected NavHostController for seeded destination cases (no production deep links exposed), then assert route plus visible root. Use composed real screen controls with cached official fixtures / injected repository results for loading/empty/error/success variants; never label fixture screenshot live. Terra keys permit `performScrollToKey` on `terra_content`, plus `terra_back` and `terra_header_refresh`. Home has `home_content`, `home_module_search`, `home_department_*`, `catalog_item_*`, `top_language_button`. Use genuine Android emulator screenshots at API 29/35, phone portrait and small width/font scale 1.3–1.5, plus landscape and insets; mark entire item scrolled through, not merely root. Keep screenshots only for real executions; source finding vs reproduced clipping distinct.

## New functionality: verified source placements
- Autonomous Planet Hunter is `AutonomousPlanetHunterCard()` in XilonDiscoveryScreen, lazy key `autonomous_planet_hunter`. Hidden Planet Hunter is the distinct published-transit panel within Deep Hunt → TTV. Atmosphere Decoder is a distinct section inside Advanced Discovery → JWST spectroscopy. None adds a NavHost route.
- Asteroid Defense consists of `OfficialNearEarthObjectsCard()` and `OfficialNeoEphemerisCard()` in TerraFrontierScreen, two separate lazy keys; cover request idle, unloaded, service-error, returned-position figures and source switching independently.
- Gravitational Wave Explorer is `OfficialGravitationalWaveCard()` in TerraFrontierScreen, lazy key `official_gravitational_waves`; cover actual fixture chart and label clipping separately from idle state.
- NASA official SPOC importer is an independent card in Xilon, key `official_spoc_dv`; don't confuse a successful Official SPOC match with local planet-hunter coverage.

## Constatare din capturi și jurnale

- La 412 dp: 52 PNG înainte și 52 după; 27/27 rute de test după. [Artefact](https://github.com/Xilonalpha/farafals/actions/runs/50503107446/artifacts/17316600827). La 360 dp: 51 PNG înainte și 51 după, dar ruta camerei a eșuat. [Artefact](https://github.com/Xilonalpha/farafals/actions/runs/50503107446/artifacts/17316740181). Am verificat vizual un eșantion din seria 412; nu este inspecție exhaustivă a fiecărui PNG.
- Eroarea AR de la 360 dp apare după atingerea cardului, în `assertDoesNotExist` → `ComposeIdlingResource`. Acel test nu acordase permisiunea camerei, deci nu era o dovadă de blocare a Camera2. Codul pornea însă senzorii în spatele dialogului propriu. După corecție, fluxul fără permisiune rămâne testat cu sincronizare Compose, iar camera virtuală are probă separată cu două timestampuri de cadre consumate efectiv de TextureView. Nu înseamnă test pe cameră fizică.
- La API 29, prima stivă originală arată o alocare finală de 272 B în `AndroidContentCaptureManager` la crearea unui `AndroidComposeView`, la limita Java de 16 MiB. Aceasta este alocarea care a eșuat, nu alocarea identificată ca sursă a consumului. Nu există din acel jurnal dovada că Deep Hunt sau Camera2 a produs acel consum. Colectăm limitele VM și cinci puncte de memorie la reluarea izolată, fără schimbarea limitei heap a aplicației.
- Camera2 avea un `Surface` nepăstrat/nereeliberat explicit, iar o eroare de pornire a fluxului era înghițită. Se păstrează resursa pentru închidere și se propagă eroarea pe firul UI; senzorii sunt opriți când ruta nu mai este activă.

## Inventar de traduceri și trasee suplimentare

- `python3 repair_audit/ui_visual/check-localization.py` inventariază cheile Android și expresiile de verificat din sursele Kotlin. Cele 20 de chei Android există în toate cele trei directoare de traducere, pe lângă limba implicită. Comparația nu certifică textele dinamice sau WebView. Am reutilizat traducerile deja existente în loc să dublez aliasurile; inventarul raportează separat coliziunile vechi.
- Rutele detaliului de investigație, dovezilor, anomaliilor, ipotezelor și descoperirilor au un caz vizual cu date locale marcate TEST, care nu reprezintă observații. Testul funcționează pe emulator, fără inițierea unei analize sau contact în afara aplicației. Ecranul Pro are un caz fără achiziție. Nu se deduce validarea acestor trasee înainte ca artefactele să le confirme.

Testul offline Terra de pe API 35 a expirat înainte de apăsarea manuală, așteptând încheierea reîmprospătării automate (`ReleaseRouteAndOfflineTest.kt:252`). Când Android nu are transport Internet activ, repo-ul afișează direct cache-ul sau N/A, fără a lansa toate cererile HTTP. Succesul unei conexiuni și datele oficiale continuă să fie verificate prin căile existente.

## Control independent AR și memorie

[Artefact 412 dp, rulare AR](https://github.com/Xilonalpha/farafals/actions/runs/50505625584/artifacts/17317201540): ruta fără permisiune a capturat dialogul real și a trecut după corecție. Captura rutei cu permisiuni acordate în shell a rămas în Home, cu două timestampuri zero; această rulare nu a ajuns la camera live și nu permite o concluzie despre driver. Următoarea verificare începe fără permisiuni, deschide cardul prin atingere, apasă dialogul aplicației și butoanele Android cu pointer real, apoi cere două timestampuri crescătoare; nu substituie un control semantic și nu suprimă testul inițial fără permisiune. Păstrează diagnosticul CameraService.

La 320 dp / API 29, reluarea izolată a Deep Hunt a trecut în ambele variante. În candidatul AR măsurat, Java a folosit aproximativ 7,5 MB înainte de rută, 10,7 MB înainte de prima captură și 13,2 MB înainte de captura TTV, cu `Runtime.maxMemory()` de 512 MiB. Capturile nu au produs o creștere persistentă de ordinul megabyților în aceste puncte. Vechiul proces comun a raportat alt plafon de creștere (16 MiB); motivul diferenței nu a fost stabilit, iar două măsurători la momente fixe nu sunt un profil al tuturor alocărilor.

## Analiza statică integrală a suprafețelor Kotlin

`python3 repair_audit/ui_visual/check-layout.py --out <cale>` produce CSV tabulat și JSON, cu fișier, număr de linie, coloană, context și tip de risc pentru fiecare apariție a limitelor de text, dimensiunilor, rândurilor/derulării, dialogurilor, Canvas, fonturilor și insets. Inventarul acestui lot găsește **77 fișiere Kotlin de interfață, 2.691 de apariții relevante**. Nu toate dimensiunile fixe sunt defecte: se separă spațierea, pictograma dintr-o zonă de atingere, suprafața de grafic și limitele de previzualizare cu detaliu accesibil. Marcajele rămân de revizuit acolo unde codul nu poate decide comportamentul efectiv.

- **Deep Hunt:** formularele au derulare, iar câmpurile înguste se așază vertical la font mare; valorile științifice nu mai sunt reduse la o singură linie cu elipsă. Acțiunea orbitelor are înălțime minimă, nu fixă.
- **Advanced Discovery:** formularele Gaia și MAST și grupurile de indicatori se pot așeza pe rânduri suplimentare. Titlul catalogului și numărul modulelor nu mai concurează pe aceeași linie. Explicația telescopului nu mai stă în stratul decupat al graficului.
- **Investigation Detail / Synthesized Research:** numele surselor se împart natural pe rânduri; referințele tactile au cel puțin 48 dp; detaliile și formularul dialogului pot fi derulate. Previzualizările deliberate își păstrează accesul la textul integral.
- **TSM / grafice:** dialogul de simulare are derulare cu tastatură și acțiuni care se mută pe alt rând; etichetele JWST folosesc spațiul disponibil; dashboardul web permite zoom și rearanjează cardurile în două coloane la lățime mică; graficul de fotometrie indică fluxul relativ și offsetul temporal în minute.
- **Proba AR la 412 dp:** [capturile și jurnalul](https://github.com/Xilonalpha/farafals/actions/runs/50507278182/artifacts/17317998402) arată dialogul aplicației încă vizibil după ce Android raportase acordarea permisiunii; CameraService enumera o cameră virtuală, dar nu înregistra nicio deschidere. Se resincronizează acum permisiunea la revenirea activității și se folosește explicit rezultatul Android. Nu este dovadă că preview-ul a trecut; verdictul vine din noul test al cadrelor.
- Matricea include portret normal la toate cele șase lățimi, portret la 130/150/200%, plus peisaj la 130/150/200%, cu comparație pe aceiași parametri. Pentru rezultatele populate, testul confirmă că dashboardul a încărcat obiecte reprezentabile și că secțiunea JWST afișează binuri publicate; formularul de investigație cere tastatură afișată efectiv. Compilarea și inventarul nu atestă randarea, accesibilitatea tuturor rutelor sau achiziția hardware.

## Probe efective pe `fb61ed3`

[Execuția comparativă](https://github.com/Xilonalpha/farafals/actions/runs/50509143358) a publicat artefacte pentru toate cele 13 configurații. Au trecut **339/390** execuții înainte și **357/390** după; acestea sunt execuții de caz pe configurație, nu ecrane distincte. Niciuna dintre configurații nu a trecut toate cazurile obligatorii. Numerele PNG sunt din indicii de captură, nu o afirmație că imaginile au fost inspectate individual.

| dp de pornire | API | font | orientare | cazuri înainte → după | PNG înainte → după | probe |
|---:|---:|---:|---|---:|---:|---|
| 320 | 29 | 100% | portret | 27 → 28 / 30 | 59 → 61 | [artefact](https://github.com/Xilonalpha/farafals/actions/runs/50509143358/artifacts/17318029586) |
| 320 | 35 | 130% | portret | 26 → 28 / 30 | 53 → 61 | [artefact](https://github.com/Xilonalpha/farafals/actions/runs/50509143358/artifacts/17318309424) |
| 320 | 35 | 150% | portret | 26 → 28 / 30 | 54 → 61 | [artefact](https://github.com/Xilonalpha/farafals/actions/runs/50509143358/artifacts/17318991466) |
| 320 | 35 | 200% | portret | 24 → 27 / 30 | 51 → 56 | [artefact](https://github.com/Xilonalpha/farafals/actions/runs/50509143358/artifacts/17318688832) |
| 360 | 35 | 100% | portret | 28 → 28 / 30 | 59 → 61 | [artefact](https://github.com/Xilonalpha/farafals/actions/runs/50509143358/artifacts/17318877723) |
| 393 | 35 | 100% | portret | 27 → 28 / 30 | 58 → 61 | [artefact](https://github.com/Xilonalpha/farafals/actions/runs/50509143358/artifacts/17318702373) |
| 393 | 35 | 200% | portret | 25 → 27 / 30 | 54 → 56 | [artefact](https://github.com/Xilonalpha/farafals/actions/runs/50509143358/artifacts/17319152326) |
| 412 | 35 | 100% | portret | 27 → 28 / 30 | 58 → 61 | [artefact](https://github.com/Xilonalpha/farafals/actions/runs/50509143358/artifacts/17319225586) |
| 480 | 35 | 100% | portret | 25 → 25 / 30 | 55 → 55 | [artefact](https://github.com/Xilonalpha/farafals/actions/runs/50509143358/artifacts/17318867040) |
| 600 | 35 | 100% | portret | 28 → 28 / 30 | 59 → 61 | [artefact](https://github.com/Xilonalpha/farafals/actions/runs/50509143358/artifacts/17318607117) |
| 360 | 35 | 130% | peisaj | 25 → 28 / 30 | 53 → 59 | [artefact](https://github.com/Xilonalpha/farafals/actions/runs/50509143358/artifacts/17319405335) |
| 360 | 35 | 150% | peisaj | 26 → 28 / 30 | 54 → 59 | [artefact](https://github.com/Xilonalpha/farafals/actions/runs/50509143358/artifacts/17319081074) |
| 360 | 35 | 200% | peisaj | 25 → 26 / 30 | 54 → 55 | [artefact](https://github.com/Xilonalpha/farafals/actions/runs/50509143358/artifacts/17318149748) |

Un caz în peisaj a raportat `maxHeight(-54)` atât înainte, cât și după, iar proba Camera2 nu a demonstrat creșterea timestampurilor de previzualizare. CI standard și APK-ul debug au trecut, dar rezultatul nu închide auditul vizual și nu validează camera unui telefon fizic. Inspecția individuală a celor 22 de module rămâne separată.

## Cauze confirmate de stivele complete

[Execuția pe ed71c81](https://github.com/Xilonalpha/farafals/actions/runs/50511825134) identifică în peisaj la 130% `EvidenceGraphScreen.kt:100`, nu ecranul Pro. Când o etichetă a grafului este sub viewport, apelul care măsoară implicit textul la desenare poate construi `maxHeight` negativ. Acum desenul folosește dimensiunile măsurate explicit și graful rămâne decupat la marginea canvasului; zoomul, deplasarea și semnificația culorilor nu se schimbă.

La 200% în peisaj, testul JWST nu a putut derula la selectorul de bin din cardul înalt. Selectorul și măsurătorile au acum un element derulabil separat; proveniența și exportul nu se schimbă. Cele două corecții trebuie verificate pe emulator. În aceeași rulare au rămas fără confirmare graficele populate din dashboard (date sau randare), traseul investigației la 200% și cadrele Camera2. Erorile nu sunt mascate.

[Proba ulterioară pe b3baaa9](https://github.com/Xilonalpha/farafals/actions/runs/50514515896/job/155865899933) a reprodus `maxHeight(-54)` înainte, dar nu după corecție, la 360 dp de pornire / peisaj / 130%. După corecție au trecut 29/30 de cazuri; singura eroare a acelui job a fost Camera2. [La 320 dp / Android 10](https://github.com/Xilonalpha/farafals/actions/runs/50514515896/job/155865900006), au reapărut erori de heap cu plafon de creștere de 16 MiB pe mai multe trasee, inclusiv unele fără cameră; acest lucru nu identifică proprietarul alocărilor. Se păstrează logul de pornire per proces și se notează heap-ul fără a-i impune altă limită. Pentru Arhiva Exoplanetară testul cere și existența efectivă a punctelor SVG și păstrează captura eșecului. Pentru Camera2 se înregistrează separat permisiunea, prezența `TextureView`, disponibilitatea suprafeței și timestampurile. Aceste schimbări nu transformă cazuri eșuate în cazuri trecute.

### Investigații de pe Home, la font mărit

La 200%, cazul investigației nu a găsit rândul complet vizibil după ce lista a compus cardul părinte. Titlul proiectului nu mai este limitat la o singură linie, iar antetul cardului rezervă lățime acțiunii Arhivă. Testul continuă derularea până la rând și cere vizibilitate înainte de apăsarea tactilă; nu trece direct pe ruta destinație. Validarea pe emulator rămâne obligatorie.

### Noul prag Android și păstrarea probelor de memorie

`minSdk` este 30 (Android 11); `compileSdk` și `targetSdk` rămân 36. Instrumentarea rulează API 30–36, inclusiv 12L, iar matricea vizuală păstrează lățimile și cazurile de pe Android 15 și adaugă probe pe Android 11–14 și 16, inclusiv la font 200% în portret și peisaj pentru Android 14–16. Cazurile API 29 și erorile de heap rămân documentate în probele istorice de mai sus. Încetarea compatibilității cu Android 10 nu constituie remediere a memoriei. Rapoartele de execuție per rută și limitele heap trebuie citite separat pentru fiecare API înaintea oricărui verdict.

### Încărcarea dashboardului în timpul importului

În implementarea anterioară, atât cititorii catalogului, cât și importul paginat NASA foloseau același mutex. Un Dashboard deschis în timpul importului putea rămâne în încărcare până la terminarea tuturor cererilor. Inițializarea cache-ului are acum un mutex separat; importurile și scrierile rămân serializate. Datele existente păstrează proveniența și starea offline; testul cere în continuare puncte reale în SVG. Proba vizuală rămâne necesară.

Pentru camera AR, șase configurații din rularea 50517621026 au raportat permisiune acordată fără acces la un TextureView. Diagnosticul actual consemnează callbackul de permisiune, montarea suprafeței, motivul exact de eșec din Camera2 și caută cadrul în activitatea reluată. Nu atribuie emulatorului o cauză neconfirmată și nu acceptă Planetariul drept previzualizare live.

### Inventar din cod, independent de numărul modulelor

`check-components.py` generează registrul componentelor și o matrice sursă × RO/EN/IT/DE × portret/peisaj × 100/130/150/200%. Inventarul urmărește declarările Compose, apelurile și controalele, destinațiile, taburile, cardurile, dialogurile, meniurile, graficele, sloturile dinamice și atributele de accesibilitate/HTML. Nu este o listă manuală de 22 sau 27. Ierarhiile și multiplurile generate la rulare (inclusiv taburile descrise de enumuri și modelele de stare) trebuie expandate și confirmate pe emulator. În lipsa unei probe individuale a aceleiași revizii, verdictul rămâne `NOT_RUN`; fotografiile unei rute nu sunt probe implicite pentru toate componentele imbricate. Folderul `static` din artefactul vizual conține fișierele TSV și rezumatul JSON. `--receipts` primește coloanele `commit`, `component_id`, `locale`, `orientation`, `font_percent`, `verdict`, `evidence` separate prin tab; respinge duplicatele, configurațiile necunoscute și alt commit. Motivul și dovada sunt obligatorii inclusiv pentru `BLOCKED` și `NOT_APPLICABLE`.

Din sursele solicitate: etichetele de sincronizare și descrierile Home, valorile KPI/status XILON și metadatele cardurilor Anomalii/Descoperiri se pot așeza pe mai multe rânduri. În Sinteza cercetării, previzualizările rămân scurte când dialogul derulabil conține textul complet; limita câmpului de formular nu scurtează valoarea stocată. Titlul din bara fixă XILON și descrierile scurte care deschid detaliul se verifică separat la font mărit. Nicio formulă sau sursă științifică nu s-a modificat. Corectitudinea randării necesită probe, nu doar inventar.

### Stările selectabile găsite în cod

Matricea are rânduri distincte pentru ramurile `when (…Tab)` și comparațiile `…Tab == …` (inclusiv variantele numerice), plus punctele concrete de navigare cu `testTag` literal. Astfel candidatul nu raportează doar `TabRow`: enumeră și alternativele găsite în sursă. Deep Hunt are cinci ramuri nominale; Terra are cinci ramuri numerice; XILON are trei variante de listă, cu ancorele `tab_pure_tic`, `tab_nasa_curated` și `tab_transit_planner`. În Advanced Discovery, identificatorii alias și cazurile de afișare condiționată nu sunt același lucru cu intrările de catalog sau taburile vizibile simultan. Nicio ramură nu primește verdict de trecere numai pentru că a fost găsită lexical.

### Confirmări parțiale pe Android 12 și 16

După separarea mutex-ului de cache de importul NASA, ruta completă cu puncte SVG a trecut la API 31 / 360 dp / 100% și la API 36 / 412 dp / 100% și 393 dp / 200%. Rezultate: [API 31](https://github.com/Xilonalpha/farafals/actions/runs/50519374599/job/155881054652), [API 36 100%](https://github.com/Xilonalpha/farafals/actions/runs/50519374599/job/155881054663), [API 36 200%](https://github.com/Xilonalpha/farafals/actions/runs/50519374599/job/155881054305). Toate trei au trecut 29/30, cu Camera2 încă eșuată. Jurnalul arată callbackul de permisiune cameră și locație adevărat și nicio suprafață în timpul buclei testului. Proba nouă folosește `waitUntil` de la Compose după apăsările Android, pentru a permite recompunerea înainte și în timpul verificării hardware. Acest lucru nu schimbă fluxul de producție sau criteriul celor două timestampuri reale; cauza definitivă rămâne neconfirmată fără rerulare.

### Rularea completă cu sincronizarea Camera2

Pe `092315c`, [matricea completă](https://github.com/Xilonalpha/farafals/actions/runs/50524109097) a trecut 629/630 de cazuri propriu-zise. Au existat două joburi roșii: API30 a trecut 30/30, inclusiv camera, dar Android a refuzat extragerea din `/sdcard/Android/data`; API32 a trecut 29/30, testul nu a găsit butonul native permission pe tabletă și nu a atins camera. Acum capturile sunt copiate din directorul privat al aplicației debug prin `run-as`, fără acces la alte date. Dialogul de permisiune este căutat în ferestrele interactive vizibile, iar ceasul Compose este avansat după atingerea reală; în caz de eșec se păstrează o captură. Niciun criteriu de trecere nu este relaxat. Aceste două remedieri de test așteaptă rerularea. Nu s-a testat cameră fizică.

### Corecție privind orientarea probelor

Nu deducem orientarea din numele jobului. [Captura brută API34 cu font 200%](https://github.com/Xilonalpha/farafals/actions/runs/50524109097/artifacts/17325774730) este 360×800, iar configurația Android indică `port`, deși jobul era etichetat `landscape`. Confirmă cadrele camerei, **nu** layoutul peisaj. Cazurile istorice etichetate similare trebuie confirmate după geometrie, nu numărate automat. Runnerul stabilește acum un viewport lat pentru cazurile landscape. Fiecare captură consemnează dimensiunile, orientarea din configurația Android, font scale și limba de sistem, iar testul eșuează la neconcordanță. Limba de sistem nu certifică traducerea limbii selectate în aplicație. Proba măsoară layoutul lat și nu înlocuiește rotirea fizică a dispozitivului.

[Execuția pe `6f1e7c4`](https://github.com/Xilonalpha/farafals/actions/runs/50533192749) confirmă extragerea capturilor pe API30 și trecerea traseului AR pe API32. O configurație vizuală API35 și un job de instrumentare API32 nu au pornit emulatorul: erori de pregătire a arhivei SDK, apoi conexiune refuzată pe portul emulatorului. Nu sunt teste executate și nu sunt incluse la treceri.

### Verificare strictă a peisajului: rezultat intermediar

[Execuția pe `0f3e768`](https://github.com/Xilonalpha/farafals/actions/runs/50536172219) a pornit layoutul lat și verificările pe capturi. La 130% și 150% (API35), 29/30 au trecut pe fiecare configurație, cu camera AR încă eșuată. Cele trei joburi în peisaj la 200% s-au oprit înainte de final în etapa baseline, deci nu există verdict complet la 200%. Pe o configurație de tabletă au trecut testele, dar transferul capturilor a fost trunchiat. Runnerul păstrează fiecare caz, fixează un termen de 100 s pentru un test blocat (marcat nereușit), mărește fereastra globală la 120 min pentru cele două builduri și reîncearcă de până la trei ori transferul unei arhive incomplete. Nu convertește un timeout într-un rezultat trecut.

### Cauza observată a blocării AR în peisaj

Capturile la [130%](https://github.com/Xilonalpha/farafals/actions/runs/50536172219/artifacts/17329637515) și [150%](https://github.com/Xilonalpha/farafals/actions/runs/50536172219/artifacts/17329302679) sunt confirmate la 800×360, iar dialogul Android pentru locație rămâne deasupra aplicației după acordarea camerei; butoanele nu apar în viewportul capturat. Aceasta explică blocajul acestor două configurații, nu toate eșecurile istorice. Previzualizarea nu mai cere locația implicit. Locația GPS rămâne disponibilă prin controlul dedicat, iar locația manuală rămâne disponibilă fără permisiune GPS. Panoul nu declară coordonate Alt/Az locale fără poziția observatorului. Proba după corecție verifică explicit că locația nu a fost acordată și cere în continuare timestampuri Camera2 reale, crescătoare. Rerularea rămâne necesară.

### Rute la font 200% în cele patru limbi

Fluxurile existente rulează și cu română, italiană și germană pe Android 15, la font 200% în portret și peisaj, pe lângă configurațiile în engleză. Testul schimbă limba prin selectorul aplicației și verifică limba efectivă la fiecare captură; limba sistemului rămâne un câmp distinct. Probe de navigare, nu certificat de traducere pentru fiecare text sau toate componentele din inventar. Configurațiile adăugate așteaptă CI.

### Navigare individuală Deep Hunt și XILON

Matricea candidatului adaugă două cazuri obligatorii (32 total, față de cele 30 pe baseline): Deep Hunt selectează prin apăsare fizică fiecare intrare a enumului, verifică starea selectată și panoul vizibil, și salvează câte o captură. XILON selectează fizic TIC/TOI, preseturi locale și planificatorul de tranzit, verifică starea de tab accesibilă și captează conținutul corespunzător. Controalele XILON expun semantic rolul `Tab` și selecția, fără schimbarea aspectului sau a calculelor. Baseline-ul înghețat nu are aceste ancore, deci păstrează cele 30 de rute comparabile. Noile capturi probează navigarea și primul viewport, nu fiecare control, stare sau rezultat științific din panouri. Rezultatele rămân neconfirmate până la CI.


### Rezultat Camera2 și probe rămase în peisaj la 200%

[Execuția pe `76e0056`](https://github.com/Xilonalpha/farafals/actions/runs/50542579851) confirmă testul cu timestampuri Camera2 crescătoare și fără GPS în peisaj la font 200% pe API 34, 35 și 36. Fiecare dintre cele trei joburi are 29/30 rute după corecție: rămâne eșecul traseului catalog Advanced / spectru JWST. La 130% și 150% în peisaj, API35 are 30/30 pe fiecare. API34 în portret 320 dp/200% are 30/30. Un job API35 la 200% în peisaj a avut și o eroare separată de transfer al capturilor. Aceste rezultate certifică doar emulatorul și configurațiile numite, nu camera fizică ori erorile intermitente în alte configurații.

[Execuția în patru limbi](https://github.com/Xilonalpha/farafals/actions/runs/50545016405) a surprins și eșecuri distincte ale întâlnirii investigației locale de test, la 200% în română (peisaj) și în germană (portret). Candidatul localizează secțiunea prin cheia listei, apoi așteaptă materializarea rândului Room înainte de apăsarea fizică și verifică părăsirea ecranului Home. Catalogul Advanced folosește dimensiunea registrului real și păstrează eticheta tradusă. Traseul JWST păstrează apăsarea fizică și acțiunea Android Back, dar așteaptă închiderea dialogului și loghează separat închiderea, atingerea cardului și căutarea punctelor de spectru. Aceste schimbări nu transformă intervalele expirate în treceri și nu certifică încă rutele. În continuare nu există verdict complet pentru audit.


### Audit ergonomic: comparație cu aceeași configurație

Atașarea unei rute la un test de navigare nu dovedește ergonomia. Pentru acest lot, etalonul înainte de optimizări este commitul imuabil `82ef92875ac1df5d4ee2f9567cb846364e2cd4b1`. Workflow-ul reproduce aceleași 32 de rute înainte și după, cu capturi reale și verificări explicite de viewport, orientare, font și limbă. Include peisaj 360 dp la font 100%, nu doar cazurile de accesibilitate. Comparările istorice cu etalonul mai vechi rămân în artefactele lor originale.

Schimbări candidat, constatate în sursă:
- **Home / catalog:** distanță între secțiuni de 10 dp la font normal în loc de 16 dp, marginile verticale ale cardurilor de 8 dp în loc de 12 dp, fără reducerea fonturilor (ecusonul de catalog crește la 10 sp). Ținta cardului rămâne minimum 48 dp; zona de siguranță a butonului flotant nu se schimbă.
- **Deep Hunt:** doar listele de mono-tranzite, TTV și obiecte pentru urmărire primesc spațiere compactă. Marginile listei derulează împreună cu rezultatele, în loc să scurteze permanent zona utilă. La font mărit padding-ul cardurilor rămâne 16 dp. Niciun text, rezultat sau acțiune științifică nu este eliminat. Scout și TSM nu sunt validate ergonomic prin această schimbare.
- **Advanced Discovery / JWST:** catalogul și taburile împart o singură bandă, iar filtrul de an apare numai când separă un subset real. Textul secundar este păstrat în dialogul catalogului. Cele două moduri JWST rămân accesibile cu ținte de minimum 48 dp; proveniența a fost mutată în conținutul derulabil în ambele moduri. Datele observate, calculele și exporturile nu se modifică.
- **Arhiva exoplanetară:** scurtăturile, proveniența, căutarea, filtrele, notele de interpretare și rezultatele intră în același flux derulabil. Sunt păstrate stările încărcare, eroare, zero rezultate și rezultatele populate. Tabloul de Bord nu primește o redesenare fără o dovadă separată.

Artefactul `ergonomic-visible-bounds.tsv` salvează limitele vizibile în dp pentru repere observate în capturile Home / Deep Hunt / Advanced (captură, reper, stânga, sus, lățime, înălțime). Este o măsurătoare geometrică, nu o validare a lizibilității sau a textului complet. Fiecare pereche se compară numai pentru aceleași stări; încărcarea, datele live și datele din cache pot diferi chiar între două porniri apropiate. Capturile noi nu sunt încă inspectate și nu există verdict vizual pentru toate ecranele, stările sau limbile.


### Două probleme de ergonomie reproduse în capturi

- [Baseline anterior, API36 în peisaj 800×360 la font 200%](https://github.com/Xilonalpha/farafals/actions/runs/50542579851/artifacts/17332926291): `after/advanced-discovery-modules.png` afișează titlul, contorul și butonul Închide, dar **niciun rând de modul**; rămâne numai începutul introducerii. Logul rutei expiră la 100 s fără captură cu spectrul populat. Nu atribuim întregul timeout exclusiv dialogului. Candidatul pune titlul, grupele, lista și explicațiile în aceeași listă derulabilă într-un dialog cu lățime adaptivă, păstrând acțiunea vizibilă Închide și ținte de minimum 48 dp. Proba nouă selectează fizic JWST pornind din PLATO și cere conținutul comparatorului; aceeași probă rulează înainte și după. O captură anterioară intitulată `jwst-spectroscopy-entry.png` afișa încă Home; candidatul verifică ieșirea din Home și vizibilitatea controlului înainte de captură.
- [Baseline anterior, API33 portret 393×800 la font normal](https://github.com/Xilonalpha/farafals/actions/runs/50546310730/artifacts/17334816620): `after/xilon-discovery.png` arată că Autonomous Planet Hunter ocupă aproximativ 560 px din viewportul de 800 px înaintea formularului TIC, iar identificatorul și butonul principal Scan încep aproape de marginea inferioară. Candidatul pune formularul și rezultatele scanării înaintea instrumentelor de cercetare secundare, păstrează controalele Agentului și importul SPOC integral și schimbă înălțimea fixă a butonului Scan cu una minimă de 48 dp, astfel încât acesta poate crește cu textul.
- Separat, în Scout/TSM s-au redus numai golurile de listă și card la font normal, iar sursele și filtrele TSM se pot împărți în mai multe rânduri. Aceste constatări sunt din sursă, nu din capturi de după. Nicio validare științifică sau ergonomic-exhaustivă nu este declarată pe acest candidat.


### Terra: măsurători lizibile, nu doar taburi accesibile

În [artefactul etalonului `82ef928`, Pixel emulator 360×800, font 100%](https://github.com/Xilonalpha/farafals/actions/runs/50548310355/artifacts/17335991750), `after/terra-antarctica.png` și `after/terra-hadal.png` confirmă taburi care rup cuvinte la mijloc chiar la font normal. Pe ecranul hadal, eticheta de proveniență și adâncimea au rămas într-o coloană de aproximativ 46 px și sunt sfărâmate pe mai multe rânduri. Taburile primesc lățime în funcție de text și derulare orizontală. Numele de fose rămân întregi și adâncimea cu proveniența își primește propriul rând. Unitățile, conversiile, valorile și referințele științifice nu se schimbă. Proba parcurge fizic toate cele cinci taburi, verifică selecția și notează limitele vizibile. Aceste ajustări nu sunt încă validate vizual după modificare.

Același artefact conține `terra-pipeline.png` care arată de fapt Home; captura veche nu dovedește randarea Pipeline. Noua probă cere prezența efectivă a ecranului Terra și selecția Pipeline înainte de captură. Separat, logurile în peisaj 200% pe `82ef928` arată că dialogul Advanced se închidea, iar testul depășea termenul în timpul căutării cardului Atmosphere. Proba folosește acum cheile listei și verifică un bin publicat vizibil, nu doar găsirea unei etichete. În Investigații se apasă cardul care deține acțiunea, se verifică destinația exactă și se așteaptă încărcarea titlului copiat în baza de test; verificările celor patru subecrane nu sunt eliminate.

Pentru verificarea vizuală manuală pe un artefact descărcat: `python3 repair_audit/ui_visual/compare-pairs.py <artefact.zip> --out <dosar>`. Scriptul compară dimensiunea PNG, orientarea, fontul și limba aplicației și produce imagini alăturate numai când acestea coincid. Rezultatul marchează perechile `NOT_REVIEWED`: starea și datele comparabile, proporțiile și lizibilitatea se verifică în continuare manual.


### Comparații vizuale confirmate

- [Home 360×800, API35, font 100%, engleză](https://github.com/Xilonalpha/farafals/actions/runs/50549846098/artifacts/17336369758): înainte `82ef928`, după `807e678`. În capturile `home-catalog-deep-hunt.png` sunt 5 → 6 carduri complete; cardul Deep Hunt măsoară 72 → 65 dp și păstrează titlul, ecusonul și descrierea. Ultimul card vizibil complet după optimizare este Multi-Sector Harmonic Stitcher.
- [Advanced și XILON, 800×360, API34, font 200%, engleză](https://github.com/Xilonalpha/farafals/actions/runs/50551397414/artifacts/17337711820): înainte `82ef928`, după `4ea4056`. La același rând JWST, zona vizibilă a listei 51 → 253 dp; rândul vizibil 51 → 107 dp. Testul nou cu apăsare fizică PLATO → catalog → JWST și testul comparatorului populat trec după schimbare. XILON afișează formularul TIC și Scan în primul viewport unde anterior erau importul SPOC și începutul panoului agentului. Totuși, titlul XILON e tăiat la vârful barei fixe la 200%, inclusiv după mutarea formularului. Candidatul ulterior păstrează un singur rând în antet și mută descrierea și starea AI în detalii derulabile; forma compactă „XILON” la lățime mică și font mărit păstrează numele complet în detalii. Capturile acelei schimbări rămân de verificat. Testul cu datele locale din Investigații nu a trecut în aceste artefacte intermediare.


### Terra confirmat și două defecte AR reproduse

- [Terra, API36, 800×360, font 200%](https://github.com/Xilonalpha/farafals/actions/runs/50554268167/artifacts/17337863269): `terra-hadal.png` înainte/după arată tabul Hadal 82 → 58 dp înălțime; cele cinci etichete din cadrul comparat nu mai sunt rupte pe mai multe rânduri. În [portret API35, 393×800, font normal](https://github.com/Xilonalpha/farafals/actions/runs/50554268167/artifacts/17337974432) numele complet al fosei, adâncimea și eticheta de literatură sunt lizibile, cu aceleași valori, unități și referințe. Ambele configurații au probă de selectare fizică a taburilor. Capturile inițiale Archive din același lot nu constituie o comparație de densitate validă: una surprinde încărcarea, cealaltă rezultate populate.
- În același artefact API36 la 200%, `after/catalog-ar_sky_camera.png` arată butonul de acordare a camerei suprapus peste titlul dialogului, iar `after/ar-camera-live-frame.png` arată tăierea părții de jos a butonului principal de localizare. Trecerea testului Camera2 nu validează aceste două layouturi. Candidatul face explicația de permisiune derulabilă cu acțiuni separate și mută butoanele țintei în afara scrollului detaliilor. Verificarea pentru simulator apasă efectiv opțiunea fără cameră și cere păstrarea în viewport a întregului buton de cel puțin 48 dp, fără să ceară GPS ori să trimită o comandă GoTo. Camera2, calculele și regulile monturii nu se schimbă. Capturile după aceste modificări sunt încă de verificat.

### Actualizarea dovezilor după `b15b535`

- [APK](https://github.com/Xilonalpha/farafals/actions/runs/50560139072), [instrumentare Android](https://github.com/Xilonalpha/farafals/actions/runs/50560139068) și [regresia Kotlin WASP-126](https://github.com/Xilonalpha/farafals/actions/runs/50560138866) au trecut pe `b15b535`. [Rularea vizuală pentru AR](https://github.com/Xilonalpha/farafals/actions/runs/50560138882) nu avea încă artefacte la verificare. Testele standard nu dovedesc remedierea suprapunerii sau utilizarea pe telefon fizic.
- Pe [API36, 800×360, font 200%, candidat `adae12a`](https://github.com/Xilonalpha/farafals/actions/runs/50557428273/artifacts/17339456199), atingerea cardului din Investigații a deschis destinația testată, dar titlul înregistrării locale nu a apărut în cele 8 secunde prevăzute. Etalonul a eșuat la aceeași așteptare. Pentru următoarea rulare, eșecul salvează captura reală și verifică separat prezența înregistrării de test în baza locală. Aserțiunea și cele patru subrute rămân obligatorii; cauza nu este încă stabilită.

### Investigații și XILON confirmate; verificări care rămân

- [`313da7e`, API34, 800×360, font 200%, engleză](https://github.com/Xilonalpha/farafals/actions/runs/50565525967/artifacts/17341229708): 33/33 trasee în candidat, inclusiv apăsări reale în cele patru subecrane de Investigații. `xilon-discovery.png` înainte/după arată XILON pe ambele cadre: după schimbare se văd prima dată titlul întreg, câmpul TIC și Scan; înainte, primul cadru era ocupat de SPOC și panoul agentului. Titlul din `investigation-detail.png` aparține aceleiași înregistrări locale de test, marcată sintetică, ca în diagnosticul din runda anterioară; comenzile sunt acum înaintea listei de 27 de surse. Validarea layoutului nu este validare de date științifice.
- [API35, 800×360, font 200%, engleză](https://github.com/Xilonalpha/farafals/actions/runs/50565525967/artifacts/17341628959): 33/33 trasee în candidat; totuși `ar-camera-app-permission.png` surprinde marginea acțiunii lângă bara sistemului, deși apăsarea și cadrele Camera2 trec. Noul candidat rezervă minimum 32 dp jos, fără a înlocui inseturile mai mari raportate de Android. Revizuirea cadrelor efective și camera de pe telefon fizic rămân deschise.
- [API35, 320×800, font 200%, germană](https://github.com/Xilonalpha/farafals/actions/runs/50565525967/artifacts/17341603859): `investigation-fixture-home-failed.png` arată titlul tradus în Home și antetul secțiunii rupt la mijlocul cuvintelor. Proba căuta textul brut. Candidatul caută textul afișat și pune accesul la Arhivă sub titlu la lățime mică și font mărit, fără a omite numărul, eticheta sau acțiunea. Bara principală de navigare rămâne separat de evaluat. [Rularea germană în peisaj](https://github.com/Xilonalpha/farafals/actions/runs/50565525967/job/156025504786) nu a pornit emulatorul din cauza unei erori de citire a arhivei SDK, deci nu poate fi clasificată ca rezultat vizual german.

### Confirmări la font 200% și următoarele corecții

- [Home 320×800 în germană, API35](https://github.com/Xilonalpha/farafals/actions/runs/50568067746/artifacts/17343600424): `home-investigations-populated.png` înainte/după arată aceeași investigație locală de test. Antetul cu cinci rânduri și cuvinte tăiate devine un titlu pe trei rânduri, cu cuvinte întregi și Arhiva sub titlu. Au trecut 33/33 teste ale configurației după modificare. În aceeași captură, bara de navigare încă rupe etichetele. Candidatul folosește etichete scurte la lățime mică și font mare, păstrând descrierile integrale pentru accesibilitate, toate cele cinci destinații și aspectul normal la font obișnuit.
- [Dialog AR 800×360, API35, engleză](https://github.com/Xilonalpha/farafals/actions/runs/50568067746/artifacts/17343010142): `ar-camera-app-permission.png` arată acțiunile complet deasupra barei Android. Verificat și în [germană](https://github.com/Xilonalpha/farafals/actions/runs/50568067746/artifacts/17341829889), unde denumirea simulatorului se încă rupe în interiorul cuvântului; noua traducere permite împărțirea între cuvinte. Testul Capture/Camera2 pentru API30 la 320 dp a primit permisiunea, dar textura emulatorului a rămas cu timestamp 0 pe ambele versiuni ([jurnal](https://github.com/Xilonalpha/farafals/actions/runs/50568067746/job/156033350918)); cauza nu este stabilită și camera pe telefon fizic nu este validată.
- XILON: se localizează „Preseturi locale” păstrând numărul, iar la font mare taburile pot derula orizontal, cu înălțime minimă de atingere de 48 dp. Revalidarea vizuală și deplasarea la fiecare tab prin atingere sunt încă de verificat pe noul candidat.

### Navigare compactă confirmată; bara superioară Home încă în verificare

- [Germană, API35, 320×800 la 200%](https://github.com/Xilonalpha/farafals/actions/runs/50570837309/artifacts/17344340410): capturile `home-investigations-populated.png` au aceeași investigație locală. Cele patru etichete de navigare care înainte se rupeau acum stau pe câte un rând de 24 dp. În captură titlul fix al ecranului Home rămâne ascuns lângă pictograme; aceeași problemă se vede și la [API30, 320 dp, font normal](https://github.com/Xilonalpha/farafals/actions/runs/50570837309/artifacts/17343153640). Noul candidat păstrează cele patru butoane, folosește un titlu compact când spațiul este îngust și mută descrierea și starea, nelimitate ca rânduri, în conținutul derulabil.
- [XILON, API35, 800×360 la 200%, engleză](https://github.com/Xilonalpha/farafals/actions/runs/50570837309/artifacts/17343014310): `xilon-discovery.png` confirmă „Local presets (6)” pe un singur rând; toate cele trei taburi apar distinct, iar proba de atingere le-a parcurs. Configurațiile citate de mai sus au câte 33/33 teste candidate.
- Pe [API30, 320 dp, font normal](https://github.com/Xilonalpha/farafals/actions/runs/50570837309/artifacts/17343153640), camera a trecut proba permisiunii prin atingere și a livrat cadre în progres către TextureView față de etalonul eșuat. Testul nou nu stabilește cauza nereușitei anterioare și nu certifică dispozitive fizice.

### Home telemetry and archive fetch provenance

- Exact parent `14f3309`, [320 dp Android 11 normal font](https://github.com/Xilonalpha/farafals/actions/runs/50573338734/artifacts/17344518433): the Home toolbar now displays the full SYNTHESIS word. [320 dp Android 15 at 200%](https://github.com/Xilonalpha/farafals/actions/runs/50573338734/artifacts/17345315445): the toolbar displays SYN, with SYNTHESIS, the subtitle and STANDBY readable below. Both candidate jobs ran the 33 routes without error. The second capture still showed mid-word breaks within all three telemetry columns; route success did not make the card visually acceptable.
- Candidate: allocate explicit space to the Home sync control, retain its localized accessible name, tighten metric line heights, and switch to full-width label/value rows when width and font scale make three tiles too narrow. The telemetry values, status and provenance are unchanged.
- The [Italian 320 dp/200% archive run](https://github.com/Xilonalpha/farafals/actions/runs/50573338734/artifacts/17344879369) failed the fetch-scope visibility assertion. The archive candidate reduces the width reserved by the sync control with a localized 48 dp icon button only on narrow large-font layouts; it preserves fetch-scope data and the existing visibility assertion. The provenance screenshot is taken only after that assertion, so a failed route cannot count as a matched capture.
- New renderings, widths and localizations are pending emulator evidence. The parent visual matrix did not establish complete coverage, and zero-frame emulator camera failures remain distinct from physical-camera validation.

### Archive header and emulator modal separation

- On `1685fc9`, [320 dp / 200% English](https://github.com/Xilonalpha/farafals/actions/runs/50576167811/artifacts/17346102006) shows complete telemetry metric words and a visible 48 dp sync action; [320 dp / 100% English](https://github.com/Xilonalpha/farafals/actions/runs/50576167811/artifacts/17345784358) measures the compact telemetry card at 139 dp, down from approximately 176 dp in the prior 320 dp / 100% candidate capture. The values were generated at different times, so the change is a layout comparison, not a byte-identical data replay.
- [320 dp / 200% Italian](https://github.com/Xilonalpha/farafals/actions/runs/50576167811/artifacts/17346358374) passed the previously failing archive provenance route. Both screenshots nevertheless contain a system modal saying Pixel Launcher is not responding. They are not clean visual acceptance evidence. The candidate header still clips the subtitle under its fixed toolbar; other routes in this configuration and the intermittent Android 11 Camera2 frame delivery remain open.
- Next candidate reserves the fixed compact archive toolbar for a short localized title and actions, puts the full title and subtitle in scrollable content, and gives archive source details the full card width instead of sharing their column with the refresh action. Retains the exact data and control IDs. Adds dimensions on the first viewport and captures system ANR/focus diagnostics for failed routes without suppressing system modals or changing exit codes.

### Archive first viewport and search ergonomics

- On `cb43e71`, [Italian 320 dp / 200%](https://github.com/Xilonalpha/farafals/actions/runs/50578791239/artifacts/17346749283) now passed all 33 instrumented routes with a clean archive screenshot: full heading and subtitle visible, no mid-word breaks in the fetch card, the provenance text uses 264 dp instead of 171 dp on the prior candidate. Before and after show the catalog-local/no-verified-import state, not a proof of live freshness. The input and filters are reachable without navigating away. [German](https://github.com/Xilonalpha/farafals/actions/runs/50578791239/artifacts/17347801223) and [Romanian](https://github.com/Xilonalpha/farafals/actions/runs/50578791239/artifacts/17347456181) also produced archive evidence at 320 dp / 200%.
- Those captures exposed the remaining German title break (a single final V), untranslated archive state in German/Italian, mixed Romanian filter wording, and a 152 dp empty search field driven by a long placeholder. The next candidate uses a short localized search prompt and small supporting scope text (name, TIC/KIC or method), a natural German title with real word boundaries, localized archive state labels, and “Toți candidații”. Captures and records the search field/scope bounds independently of route reachability. No source classification, query, engine, or chart changed.
- Android 11 Camera2 on `cb43e71` still failed both stages for lack of frame progression. The failure is distinct from the Italian launcher modal, which was absent in the new archive comparison. Do not treat either outcome as device coverage or full visual sign-off.

### Search capture and translation regression

- [320 dp / 200% Italian on `5171cb1`](https://github.com/Xilonalpha/farafals/actions/runs/50581284275/artifacts/17348062962): measured empty input plus explanatory scope at **100 dp** (previous Italian screenshot input about 152 dp). The input box itself is 72 dp and the search scope remains visible and readable. The [Romanian](https://github.com/Xilonalpha/farafals/actions/runs/50581284275/artifacts/17347972471) capture shows “Toți candidații” and 124 dp for the field plus two-line scope. Both emulator jobs passed all 33 routes.
- The [German artifact](https://github.com/Xilonalpha/farafals/actions/runs/50581284275/artifacts/17347996724) shows the title breaks at word boundaries, but its screenshots are partly obscured by a Pixel Launcher dialog. In the archived `failure-system-applicationDialogsAndForms.log`, the system reported an InputDispatcher ANR for its HOME activity (no focused window). Four routes failed in both the baseline and candidate. This is system-level evidence for that configuration, not proof about all failing routes or cameras.
- The APK workflow on `5171cb1` correctly failed two existing translation collision tests. The candidate removes two redundant entries and calls the existing canonical “LOCAL CATALOGUE” and “SYNC ERROR” labels, keeping localization without ambiguous reverse lookup. No tests were removed. The CI verification of this candidate remains pending.

### Advanced Discovery catalog footer and individual entries

- Exact parent `a497aad`: [Italian archive](https://github.com/Xilonalpha/farafals/actions/runs/50583860249/artifacts/17349163600) and [German archive](https://github.com/Xilonalpha/farafals/actions/runs/50583860249/artifacts/17349309301) both provide unobstructed 320 dp / 200% evidence with 33/33 routes. First viewport measurements show 100 dp and 124 dp respectively for the search with its query scope. The APK workflow, regular instrumentation, and WASP-126 regression passed.
- [German landscape at 200%](https://github.com/Xilonalpha/farafals/actions/runs/50583860249/artifacts/17350026044) exposed the Advanced Discovery dialog footer over the gesture-bar area, even though its routes passed. Candidate reserves system drawing insets with a minimum clearance; the catalog still scrolls, and the Close action has its existing minimum touch height. Candidate closes using an actual touch rather than using Back as a substitute.
- Three new test partitions iterate the canonical catalog registry dynamically, physically open each row, and capture the row/menu and entry panel separately. The candidate checks the exact selected module (AR has its separate route) and records free vs trial-or-entitled entries without acquiring an entitlement. The existing paywall probe is retained. An opened row or screenshot is not completion of the module's scientific work, exhaustive interaction, or visual review.

### Advanced Discovery narrow-toolbar and FITS actions

- The previous exact archive checkpoint `a497aad` completed all 28 visual jobs and the three regular workflows. This does not imply exhaustive visual coverage.
- On `7b8ad21`, [Italian landscape, 200%](https://github.com/Xilonalpha/farafals/actions/runs/50586443651/artifacts/17350577691) shows the modal Close action above the bottom navigation gesture, measured at y=257–316 dp on the 360 dp display. Its 22 candidate module openings and 36 routes succeeded; complete frozen-baseline comparisons are unavailable in that artifact. [Romanian 320 dp / 200%](https://github.com/Xilonalpha/farafals/actions/runs/50586443651/artifacts/17350721924) and [Android 11 English 320 dp / normal font](https://github.com/Xilonalpha/farafals/actions/runs/50586443651/artifacts/17350570944) each produced 22 unique module receipts per stage. These receipts verify entry, not module operations or full visual sign-off.
- The Romanian Technosignatures screenshot exposes a cropped app title and a catalog control that consumes four lines. The English 320 dp FITS Summary shows individual letters split across lines in PDF actions. Candidate compresses the catalog launcher into an accessible 48 dp grid button on narrow configurations, preserves the full lab identity and trial status in the catalog and its spoken description, and lets FITS buttons use the available width with intact labels. No changes to FITS parsing, validation, or export enablement rules.
- In one 320 dp / 200% English job, the partition stopped during Compose's scroll-to-matching-node diagnostic path (20 of 22 openings recorded). The new test positions the list by the catalog row's stable lazy key, then uses a real tap and the same assertions; it does not skip any item. It also photographs both FITS action groups and asserts the PDF actions stay disabled without a validated header. Runtime confirmation pending.

### Advanced panel density and capture accuracy

- Confirmed in [320 dp / 100% emulator screenshots](https://github.com/Xilonalpha/farafals/actions/runs/50589106142/artifacts/17352180156): tab bar ends at y=136 dp rather than y=196 dp, and FITS Export and Share no longer wrap letter by letter. At [320 dp / 200%](https://github.com/Xilonalpha/farafals/actions/runs/50589106142/artifacts/17351836291), the FITS controls are 256 dp wide and 56 dp high, with unchanged disabled export gate before a valid file is loaded.
- While reviewing the same 320 dp set, some Advanced panel screenshots (for example Black Holes and Live Photometry) displayed a previous panel despite valid selection semantics. The test now waits for newly submitted window frames before capture. The old affected shots are not valid panel evidence; counts of opened selections are not counts of visually verified modules.
- Confirmed defects in the usable shots: MAST batch and mount primary action rows forced long labels into many one-character lines; the asteroseismology and exomoon scenario pills squeezed the object title to a few characters per line. Candidate reflows controls based on available width and font scale, and separates the title and provenance pill at narrow widths. Callbacks, evidence labels and science data are unchanged. Visual verification of the new panels is pending.
- The API 35 EN 360 dp / 100% [job artifact](https://github.com/Xilonalpha/farafals/actions/runs/50589106142/artifacts/17350564418) reports all 36 candidate route exits as passing, but no candidate PNG transferred: the TAR was truncated and the device went offline. This workload has no candidate visual evidence for that configuration; an instrumented exit is not a screenshot verdict.

### Technosignatures populated example

The [actual 320 dp / 100% screenshot](https://github.com/Xilonalpha/farafals/actions/runs/50589106142/artifacts/17352180156) shows a large empty area above the first example's title and no legible anomaly badge alongside it. The candidate uses the adaptive scientific heading, giving the title and badge separate readable lines when their available width is narrow. The full example name, explanation, score, scientific labels, calculations and trial gate are unchanged. The visual suite captures and records the populated first-result heading separately when the trial content is present; a gated state is not counted as populated evidence. Visual verification of the new heading is pending.

### Review of the Advanced Discovery panel pairs

- Reviewed actual [320 dp / 100%](https://github.com/Xilonalpha/farafals/actions/runs/50591686514/artifacts/17353126246) and [600 dp / 100%](https://github.com/Xilonalpha/farafals/actions/runs/50591686514/artifacts/17352802451) before/after panels. MAST and mount actions use readable rows at 320 dp and retain three columns at 600 dp. The PLATO/Kepler and exomoon example names no longer break into near-single-character columns. The reviewed Black Holes, Live Photometry and Extraterrestrial Life files now display their named tabs, unlike the stale screenshots identified previously. This does not certify every panel/state or width.
- The same captures show avoidable empty space from crushed secondary content in MAST and Black Holes headers, an invisible NASA TAP sync control in Extraterrestrial Life, broken words in Live Photometry settings, and a one-character-width main-sequence estimate in the PLATO result. The [320 dp / 200% emulator evidence](https://github.com/Xilonalpha/farafals/actions/runs/50591686514/artifacts/17352567734) also exposes overlapping MAST metric labels. Candidate gives MAST metrics a two-column grid when needed, adapts the competing titles/statuses and NASA TAP action, gives both photometry actions adequate width, and reflows the PLATO age and radius fields. The original science, values, callbacks and authentication rules remain unchanged. Candidate visual review is pending.
- The standard Android instrumentation, APK build and WASP regression passed on exact c99f53c0. Visual failures on API 31 and on a Romanian landscape case are still retained; the latter's artifact reports a Pixel Launcher input-focus ANR and no passing evidence for the affected routes. Camera preview on physical hardware is not certified.

### Technosignatures status at 200% in short landscape viewports

In the [Romanian 800×360 dp / 200% emulator run](https://github.com/Xilonalpha/farafals/actions/runs/50594199008/artifacts/17353671655) the first result heading is displayed after scrolling to the row, but the anomaly badge is outside the viewport (the badge assertion fails). API 34–36 landscape jobs show the same failing route. The candidate uses the width of a short landscape viewport to place the status beside the title when the text has room, preserving the stacked portrait layout at large fonts. The visual test keeps the first result as displayed and, if the badge needs scrolling, requires a real swipe and a second capture of the visible status. It does not declare the status initially visible unless both measured bounds were recorded in the same capture. Candidate visual verification is pending.


### Normal-density lab toolbar and photometry status

- The [Android 16, EN 412 dp / 100% pair](https://github.com/Xilonalpha/farafals/actions/runs/50594837490/artifacts/17354560756) confirms the revised MAST, Extraterrestrial Life, Black Holes, Live Photometry actions, and PLATO panels. It also exposes a separate toolbar issue: the remaining-trial badge breaks into single-character lines even at normal font. The candidate measures the actual title slot and localized labels; it keeps the full title and badge when both fit, uses the compact lab title when needed, and exposes the full status in the overflow menu in every case. The four toolbar actions remain unchanged.
- Live Photometry uses a wrapping provenance/SNR row and slightly tighter vertical gaps so that the two statuses do not compete for a fixed horizontal slot. It does not shorten or remove the observation, import, empty-session or synthetic provenance label. The data classification and SNR calculation are unchanged.
- Localizes the Technosignatures scenario name, two metric labels and the evidence note in EN, RO, IT and DE without changing the illustrative durations, the measured dip amplitude, or the boundary between the two. These three candidate changes require fresh captures and regression results; no full visual verdict is claimed.


### Empty photometry session and locale evidence

- The [English 320 dp / 200% emulator evidence](https://github.com/Xilonalpha/farafals/actions/runs/50597279488/artifacts/17355097880) shows empty observer/equipment rows taking multiple lines: bare bullets, an empty AAVSO value and unlocalized labels. Before this change no measurement was present in that state. The candidate builds the visible metadata from nonblank fields, retaining their original values, and translates the individual field labels and phase. A default session still explicitly says that none is loaded; data provenance and SNR remain visible. The physical-navigation test checks the default phase and that no phantom metadata is rendered.
- The [Italian 800×360 dp / 200% candidate capture](https://github.com/Xilonalpha/farafals/actions/runs/50597279488/artifacts/17354473432) confirms the Technosignatures title and anomaly badge share the same first-result viewport (heading 736×73 dp, badge 226×24 dp). The frozen baseline lacks the matching panel in that artifact, so this is not a paired verdict. The introductory caveat was still Romanian in Italian; the candidate localizes it without changing its meaning or the example data.
- On exact 2d74d54 the APK, Android instrumentation and independent WASP regression completed successfully. Its visual job for API 35 EN 320/200 has unresolved keyboard, investigation navigation and camera permission failures in both stages. The preceding 002f9d7 visual run finished 27/28; Android 11 (API 30) had no progressing camera frames in both stages with a granted permission and available surface. No physical-device camera or complete visual sign-off is claimed.


### Empty light-curve card

The [actual 412 dp / 100% English screenshot](https://github.com/Xilonalpha/farafals/actions/runs/50599936817/artifacts/17356261444) shows a 210 dp plot with a horizontal guide and zero valid points. The empty session now shows the point count and a concise no-measurements label. No canvas is rendered when there are no points; when observations or model points exist, the same plotting math, scales, markers, errors and midpoint remain. A non-observational curve is explicitly labelled modelled. The camera/FITS action uses a shorter sentence-case label in four languages. The candidate's empty-state capture requires real navigation to the module and asserts that there is no populated canvas in the empty state. A populated light-curve visual pass remains separate.

The 3db5141 unit suite caught a localization collision between Observer and Observer Name in Romanian (case-insensitive). The candidate reuses the established Observer Name translation and keeps both collision tests enabled. No compilation or complete visual result is claimed until these run on the new commit.

### Live Photometry measured-parameter grid

- Exact 000870e passed the APK, Android instrumentation and WASP-126 regression workflows. Its [Romanian 320 dp / 200% emulator evidence](https://github.com/Xilonalpha/farafals/actions/runs/50605101344/artifacts/17358331770) and [German landscape / 200% evidence](https://github.com/Xilonalpha/farafals/actions/runs/50605101344/artifacts/17358258134) show zero points and a no-measurements label instead of the empty plot. These are empty sessions, not observation-loaded results.
- The same Romanian capture exposes a separate issue below the chart: all six measured-parameter values are present, but the rigid three-column arrangement splits labels midword. The candidate changes the grid width with the viewport and Android font scale, keeps all six values, units, numerical expressions and N/A states, and retains three columns where the labels have room. The candidate requires two columns on the narrow 200% portrait configuration and captures the metric bounds separately. New visual evidence pending.

### Real-data photometry comparison

- Static defect: the import dialog puts the archive button after text and fixed-height form fields in a non-scrollable card. At large font sizes this can obstruct the real-data workflow. The candidate gives the existing archive action a full-width 48 dp minimum, places it before the manual form, wraps time-unit controls, and lets the dialog scroll with the keyboard. No observation-processing or submission logic changes.
- The paired runner adds a separate real archive test at RO 320 dp / 200% portrait, RO 360 dp / 200% landscape and EN Android 16 412 dp / 100%. It keeps the original 36 routes. The test physically presses the real button, verifies the validated archive badge, exact TIC and at least 40 valid points, and captures both the populated curve and provenance. The official same-product FITS fetched independently: 1,926,720 bytes, SHA-256 `bf74a16f6e0c40b693a66de922e142d446cb44cee5bb7f26843062e436957f63`, primary header TIC 86396382, sector 20. This does not claim that the APK rendered it.
- Pending: inspect the numeric axes and guide/error labels on the same real observations. Existing populated plot has unit text but no numeric tick labels. All empty-state comparisons stay separate. An inaccessible or unavailable baseline is not a successful before/after pair.

### Real observations and readable axes

- The [Android 16 EN 412×800 dp / 100% pair](https://github.com/Xilonalpha/farafals/actions/runs/50608783768/artifacts/17360047275) loaded the same verified WASP-12 b TESS sector 20 product in both stages. Both rendered 16,551 valid PDCSAP samples; the candidate's upper chart edge moved from y=262 dp to y=198 dp without shrinking the 210 dp plot. The candidate also loaded 16,551 points at [RO 320×800 / 200%](https://github.com/Xilonalpha/farafals/actions/runs/50608783768/artifacts/17360329025) and [RO 800×360 / 200%](https://github.com/Xilonalpha/farafals/actions/runs/50608783768/artifacts/17360715571). The latter two frozen before stages failed to display the archive action, so they have paired dialog evidence, not paired populated plots.
- Actual RO screenshots reveal transit labels and the BJD value breaking across columns, and the short landscape viewport clipping the plot frame; even the paired normal-font chart lacked numerical axis values and a guide/error key. The candidate aligns the two flux labels to the plotted endpoint heights, shows the times at the two ends of the same axis, wraps the timing labels without breaking a BJD value, and uses a shorter plot only for short viewports. It labels the reference and positive measured-depth guide, and draws supplied positive finite uncertainties only. All data points (including in dense series) and the original plotted ranges, values and science engine are kept. Visual verification of the new axes and layout is pending.

### Five-panel narrow-layout sweep

- The [55c2ae4 WASP-12 b 320 dp / 200% emulator evidence](https://github.com/Xilonalpha/farafals/actions/runs/50613689428/artifacts/17362356526) shows the numeric axes, all 16,551 points, Romanian legend and the complete 2458853.9164 BJD value. The [412 dp / 100% evidence](https://github.com/Xilonalpha/farafals/actions/runs/50613689428/artifacts/17361388824) retains the relative flux/time units and visible legend. Comparing the same import and prior candidate, the 210 dp normal-font plot is retained; the legend adds useful height. Neither capture implies release or physical hardware certification.
- Inspected all 22 first-entry panel screenshots in the RO 320 dp / 200% artifact. First-entry inspection is not testing every tab state. Five concrete density failures: AR permission choices split words, JWST two mode labels compete for width, Smart Scope's protocol wraps beside a wide badge and the IP/port fields are squeezed, and the Cosmology and NOAA triple-column values split their units or exponents. The candidate reflows these existing controls and values when available width/font requires it, preserving the original values, behavior, permissions, colors and engines. Separate before photos are retained. The candidate records AR consent bounds, real JWST mode taps and readable endpoints/metric arrangements. Acceptance still requires actual screenshots on the exact candidate.

### Five-panel comparison and next refinements

- [RO 320×800 / 200% emulator evidence](https://github.com/Xilonalpha/farafals/actions/runs/50616709198/artifacts/17363485342) shows separate full-width AR consent buttons, readable Smart Scope protocol/connection status and full input values, two accessible JWST modes, and the complete cosmology constants with units. The same candidate's [RO landscape / 200%](https://github.com/Xilonalpha/farafals/actions/runs/50616709198/artifacts/17363008300) retains both JWST modes side by side and all three NOAA measurements with units on one row; NOAA in the portrait shot is N/A (not a matched live-value comparison). The [EN 412 dp / 100% evidence](https://github.com/Xilonalpha/farafals/actions/runs/50616709198/artifacts/17363135258) retains both selector controls and three-column metrics. Android 11 still had no advancing Camera2 frames in both stages in [one exact job](https://github.com/Xilonalpha/farafals/actions/runs/50616709198/artifacts/17362823069), despite permission and a ready surface. Readable consent is not evidence that the hardware issue is fixed.
- The captured PLATO heading breaks “Asteroseismologie” midword and the MAST target label overlaps the preceding text. Candidate separates the retained PLATO title and provider names, uses a short localized MAST field label (all existing example/preset chips remain), condenses the AR camera CTA without changing the consent action, aligns metric labels with values when a single-column grid has enough room, and localizes the NOAA status and bulletin count. Actual captures for these refinements remain pending. No changes to data sources, networking, observations, equations, or inference.

### Narrow labels, first viewport, and transit radar

- The matched [previous RO 320 dp / 200%](https://github.com/Xilonalpha/farafals/actions/runs/50616709198/artifacts/17363485342) and [candidate RO 320 dp / 200%](https://github.com/Xilonalpha/farafals/actions/runs/50619696817/artifacts/17364261294) captures confirm the PLATO content title fits one line, the archive target label does not intrude into the preceding explanation, and the camera grant CTA height decreases from 98 to 55 dp while staying full width. The cosmology metric block shrinks from 324 to 192 dp with the same three values and units. The API 30 camera frame test passes in [one new Android 11 run](https://github.com/Xilonalpha/farafals/actions/runs/50619696817/artifacts/17364451119); earlier zero-frame runs remain recorded and physical hardware has not been tested.
- The same captures show the selected PLATO tab itself is cut at both edges and the empty FITS panel places detailed format help before the primary import. The candidate shortens only the lab strip labels of three long tabs at enlarged fonts on narrow displays; accessibility and the catalog keep their full names. FITS keeps the same empty state, metadata fields and file formats, but puts import controls above the detailed help and preserves the export validity gate. Sky Radar uses a wrapping introductory heading and a responsive result title/timing badge, without changing its estimates, GPS permissions, alerts or mount callbacks. New candidate capture verification is pending.

### Residual-only Android 15 rerun

On 0988e96 the EN 320 and 393 dp portrait / 200% emulator runs failed the same three routes. Their actual screenshots display a Pixel Launcher ANR over the investigation form, native AR permission dialog, and investigation graph. SQLite diagnostics retain the fixture after the failed return. This establishes what obstructed those inputs, not a general Camera2 or application root cause. The new form no longer spends the remaining viewport on an oversized editor: fields and submit are in a scrollable surface that respects the IME. The residual workflow isolates each of the six configuration/route pairs on a fresh emulator and retains native permission, progressing frame, physical navigation, IME visibility and touch assertions; an ANR remains a failure. The original matrix and workflows remain available for other changes, but the explicit focused run does not repeat completed configurations or the frozen baseline. Hardware and production bundle remain separate.

The final outstanding Romanian 320 dp / 200% configuration on 0988e96 subsequently finished with 34/37, failing those same three routes. The separate `[focused-ui] [ro-only]` push selects only those three Romanian candidate jobs from that originally pending configuration. It does not rerun the six English replacement checks or the other completed configurations. This follow-up changes test scope only, not the APK source.
