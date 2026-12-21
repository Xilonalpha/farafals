# Deduplicated UI surface inventory

This inventory answers **what is in the source**, separately from **what was
observed in a specific device configuration**. It does not reopen any completed
test and contributes no new runtime passes.

## Reproduce

From the repository root:

```sh
PYTHONDONTWRITEBYTECODE=1 python3 repair_audit/ui_visual/check-surfaces.py --out /tmp/sintesys-surfaces
PYTHONDONTWRITEBYTECODE=1 python3 repair_audit/ui_visual/check-components.py --out /tmp/sintesys-components
```

The first command emits `ui-surfaces.tsv` (canonical UI identity, parent, kind,
source anchor and evidence scope), `ui-surface-aliases.tsv` (alternate entries and
their canonical destinations), and `ui-surfaces-summary.json`. The second
emits the existing broader candidate inventory and per-configuration evidence
matrix; its lexical counts cannot be added to the semantic counts. IDs exclude
source line numbers; source lines point to the current checkout. The modal
source-candidate IDs include occurrence indices within the containing
function, so reorderings of multiple same-kind modals still need review.

## Reconciled source snapshot

Source commit: `0988e965be53924c054064e3bb0815fd366fc1e9`.

| Kind | Count | Interpretation |
|---|---:|---|
| Route screens | 13 | Independent root destinations |
| Route subscreens | 4 | Evidence, anomalies, hypotheses, discoveries under an investigation |
| Primary tabs/module surfaces | 35 | 22 Advanced Discovery + 5 Deep Hunt + 5 Terra + 3 XILON |
| Subtabs | 15 | 2 JWST, 4 MAST Batch, 2 fullscreen AI, 7 curated TIC WebView views |
| Persistent panels | 5 | 3 Terra (official NEO, ephemerides, GW), 2 XILON (SPOC and the autonomous hunter) |
| App overlays | 28 | Explicit fullscreen AI modal plus source modal/menu sites; AR consent tracked as a state instead of counted twice |
| Conditional/runtime contexts | 37 | Data/status branches, targeted IME/AR/FITS contexts, contextual paywalls, fallback presentations and parameterized entry |
| **Canonical inventory rows** | **137** | All the above, not 137 screens and not 137 validated renderings |

There are 19 navigation patterns but 17 canonical route screens/subscreens.
The parameterized `advanced_lab?tab={tab}` and `xilon_discovery?tic={tic}` entries
are aliases, not separate screens, but their different initial contexts remain
visible in the inventory. Advanced Discovery declares 27 enum values; 22 are
shown in its canonical tab/catalog registry and five are routed through
`canonicalModule()`. A module accessed from both the strip and catalog is
counted once. AR has its own full-screen rendering, reached via the AR module;
do not count that as another NavHost route. Both curated TIC reports remain
distinct; HTML controls need WebView evidence. Known TIC 141913165 native
fallbacks are states of their corresponding subjects, not extra scientific
subjects. The four MAST Batch job filters are alternate subviews, not routes.

## Observation boundaries

- Every row here is **source-only**: none has been promoted to pass, fail or
  not applicable based on inference. Prior route and screenshot results remain
  in `UI_VISUAL_AUDIT.md` and their artifacts. The former 7 pending + 2 failing
  configurations are **configuration jobs**, not 9 UI identities.
- Dialogs, the platform IME and the permission controller have their own focus
  and clipping behavior. The modal source and its invoking route or approved/
  denied/unavailable context must be checked together. First-screen evidence
  cannot establish whether these overlays work.
- Lists of catalog records, filters composed with search results, data-dependent
  charts, provider failures and camera/system/device states are not a finite
  enumeration of live instances. A parameterized or conditional renderer
  requires evidence of the intended populated/empty/error/gated state, not just
  one row's presence or a screenshot of a different mode.
- This is a source inventory of deterministic routes, named selector families
  and selected conditional renderers, not a proof of coverage of every child
  view, native/HTML fallback or dynamic state. The separate lexical inventory
  retains unresolved controls and renderer candidates without promoting them to
  certified screens. Previously captured evidence applies only to its exact
  commit, viewport, font, language, route and data state.

## Disk browser update after e555bfc

The historical table above is frozen. The old scanner stopped when it looked
for ExoplanetUiState branches and an in-memory candidate list on the disk
dashboard. Its probes now cover the actual NASA and mixed renderer states,
including empty, error and paging. The XILON browser also has explicit
loading, retry, empty and navigation states. Current source count is 148
canonical entries and 7 aliases (19 navigation patterns): 13 screens,
4 subscreens, 35 tabs, 15 subtabs, 5 panels, 30 overlays and 46 states.
These are static counts. Rerun check-surfaces.py on the candidate SHA for
the source anchors. No new device evidence is implied.

The dashboard renderer-loss retry is a separate source-only state. It has not been exercised on an Android device.
