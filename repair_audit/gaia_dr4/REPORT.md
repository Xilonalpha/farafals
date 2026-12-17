# Gaia DR4 — lot 114 revision
Archives 104–114 scanned for Gaia DR4 text in Kotlin, Java, XML, JSON, Markdown and TXT. Only reports in 113–114 matched. Earlier archives not available for byte inspection.
Added independent DR4 TAP health probe and DR4-first investigation catalogue selection when probe reports online. DR3 remains available and retains historic IDs. DR4 IDs are namespaced; reference epoch read from catalogue. Existing exoplanet vetting and stellar-property crossmatch remain DR3 intentionally; no claim of DR4 vetting or orbital pipeline integration.
ESA schema: https://gea.esac.esa.int/archive/documentation/GDR4/Gaia_archive/chap_datamodel/sec_dm_main_source_catalogue/ssec_dm_gaia_source.html
Live curl probe failed DNS resolution; no Android compilation or live response validation. Static checks only. No fallback after an individual DR4 query failure; DR3 selected when DR4 health is not online.
