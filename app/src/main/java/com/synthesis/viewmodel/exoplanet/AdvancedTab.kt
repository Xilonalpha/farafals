package com.synthesis.viewmodel.exoplanet

internal enum class AdvancedModuleGroup { OBSERVATION, PLANETARY, COSMOLOGY }

enum class AdvancedTab(
    val title: String,
    val isYear2026: Boolean = true,
    val isFreeTier: Boolean = false,
    internal val catalogGroup: AdvancedModuleGroup? = AdvancedModuleGroup.PLANETARY
) {
    PLATO_SEISMOLOGY("Asteroseismologie Kepler/TESS", catalogGroup = null),
    PLATO_ASTEROSEISMOLOGY("Asteroseismologie Kepler/TESS"),
    JWST_SPECTRA("JWST Transmission Spectra", catalogGroup = null),
    JWST_SPECTROSCOPY("JWST Spectroscopy"),
    EXOMOON_OCEANS("Exomoon Tidal Oceans"),
    SPACE_WEATHER("Magnetosphere Shielding", isFreeTier = true),
    BIOSIGNATURES("Biosignatures"),
    TECHNOSIGNATURES("Technosignatures"),
    DILUTION_RESCUE("Gaia Dilution Rescue", catalogGroup = null),
    FALSE_POSITIVE_RESCUE("False Positive Rescue"),
    HARMONIC_STITCH("Harmonic Stitcher", catalogGroup = null),
    HARMONIC_STITCHER("Harmonic Stitcher"),
    CLIMATE_SIMULATOR("1D Climate Model"),
    LIVE_SKY_RADAR("Live Sky Radar", catalogGroup = null),
    SKY_RADAR("Sky Radar", catalogGroup = AdvancedModuleGroup.OBSERVATION),
    EXTRATERRESTRIAL_LIFE("Extraterrestrial Life"),
    MAST_BATCH("MAST Batch", catalogGroup = AdvancedModuleGroup.OBSERVATION),
    MAST_SYNC("MAST Sync", catalogGroup = AdvancedModuleGroup.OBSERVATION),
    SMART_SCOPE("Smart Scope", catalogGroup = AdvancedModuleGroup.OBSERVATION),
    FITS_SUMMARY("FITS Summary", catalogGroup = AdvancedModuleGroup.OBSERVATION),
    TELESCOPE_VISION("Telescope Vision", catalogGroup = AdvancedModuleGroup.OBSERVATION),
    TELESCOPE_CONTROL("Telescope Control", catalogGroup = AdvancedModuleGroup.OBSERVATION),
    LIVE_PHOTOMETRY("Live Photometry", catalogGroup = AdvancedModuleGroup.OBSERVATION),
    AR_SKY_CAMERA("AR Sky Camera", catalogGroup = AdvancedModuleGroup.OBSERVATION),
    BIG_BANG_COSMOLOGY("Big Bang Cosmology", isFreeTier = true, catalogGroup = AdvancedModuleGroup.COSMOLOGY),
    BLACK_HOLES("Black Holes", isFreeTier = true, catalogGroup = AdvancedModuleGroup.COSMOLOGY),
    ROMAN_MICROLENSING("Microlentile OGLE / MOA");

    internal fun canonicalModule(): AdvancedTab = when (this) {
        PLATO_SEISMOLOGY -> PLATO_ASTEROSEISMOLOGY
        JWST_SPECTRA -> JWST_SPECTROSCOPY
        DILUTION_RESCUE -> FALSE_POSITIVE_RESCUE
        HARMONIC_STITCH -> HARMONIC_STITCHER
        LIVE_SKY_RADAR -> SKY_RADAR
        else -> this
    }

    companion object {
        internal val catalogModules: List<AdvancedTab> = entries.filter { it.catalogGroup != null }
    }
}
