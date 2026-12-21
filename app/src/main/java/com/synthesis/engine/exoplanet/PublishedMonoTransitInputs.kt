package com.synthesis.engine.exoplanet

import com.synthesis.domain.model.exoplanet.MonoTransitCandidate

internal object PublishedMonoTransitInputs {
    /** Published example, not a local FITS extraction. See repair_audit/mono_transit. */
    fun toi2180(engine: MonoTransitHunterEngine): MonoTransitCandidate =
        engine.analyzeSingleTransit(
            ticId = "298663873",
            candidateName = "TOI-2180 b (published single-transit example)",
            sector = "s0019",
            epochBtjd = 2458830.7652 - 2457000.0,
            transitDurationHours = 1.0040 * 24.0,
            transitDepthPpm = 0.004766 * 1_000_000.0,
            stellarTeffK = 5695.0,
            stellarRadiusSun = 1.636,
            stellarMassSun = 1.111,
            stellarDistancePc = null,
            apparentMagV = 9.2,
            impactParameter = 0.100,
            sourceCitation = "Dalba et al. (2022), AJ 163:61, §2.1 and Tables 2–3",
            sourceUrl = "https://doi.org/10.3847/1538-3881/ac415b"
        )
}
