package com.synthesis.data.remote.dto

import com.google.gson.annotations.SerializedName

data class ToiSurveyCountDto(
    @SerializedName("rows_count") val rowsCount: Long? = null,
    @SerializedName("distinct_keys") val distinctKeys: Long? = null,
    @SerializedName("min_toi") val minToi: String? = null,
    @SerializedName("max_toi") val maxToi: String? = null,
)

data class TessObjectOfInterestDto(
    @SerializedName("toi") val toi: Double? = null,
    @SerializedName("tid") val tid: Long? = null,
    @SerializedName("tfopwg_disp") val tfopwgDisp: String? = null,
    @SerializedName("pl_orbper") val plOrbPer: Double? = null,
    @SerializedName("pl_trandurh") val plTranDurH: Double? = null,
    @SerializedName("pl_trandep") val plTranDep: Double? = null,
    @SerializedName("pl_rade") val plRadE: Double? = null,
    @SerializedName("pl_insol") val plInsol: Double? = null,
    @SerializedName("pl_eqt") val plEqt: Double? = null,
    @SerializedName("st_tmag") val stTmag: Double? = null,
    @SerializedName("st_dist") val stDist: Double? = null,
    @SerializedName("st_teff") val stTeff: Double? = null,
    @SerializedName("st_rad") val stRad: Double? = null,
    @SerializedName("ra") val ra: Double? = null,
    @SerializedName("dec") val dec: Double? = null,
    @SerializedName("toi_created") val toiCreated: String? = null,
    @SerializedName("rowupdate") val rowUpdate: String? = null,
    @SerializedName("archive_toi_key") val archiveToiKey: String? = null,
    @SerializedName("pl_tranmid") val transitMidpointBjd: Double? = null,
    @SerializedName("pl_tranmiderr1") val epochErrorPlus: Double? = null,
    @SerializedName("pl_tranmiderr2") val epochErrorMinus: Double? = null,
    @SerializedName("pl_tranmidlim") val epochLimit: Int? = null,
    @SerializedName("pl_orbpererr1") val periodErrorPlus: Double? = null,
    @SerializedName("pl_orbpererr2") val periodErrorMinus: Double? = null,
    @SerializedName("pl_orbperlim") val periodLimit: Int? = null,
    @SerializedName("ctoi_alias") val ctoiAlias: String? = null,
    @SerializedName("pl_trandurherr1") val durationErrorPlus: Double? = null,
    @SerializedName("pl_trandurherr2") val durationErrorMinus: Double? = null,
    @SerializedName("pl_trandurhlim") val durationLimit: Int? = null,
    @SerializedName("pl_trandeperr1") val depthErrorPlus: Double? = null,
    @SerializedName("pl_trandeperr2") val depthErrorMinus: Double? = null,
    @SerializedName("pl_trandeplim") val depthLimit: Int? = null
)

data class KeplerKoiDto(
    @SerializedName("kepoi_name") val kepoiName: String? = null,
    @SerializedName("kepler_name") val keplerName: String? = null,
    @SerializedName("kepid") val kepId: Long? = null,
    @SerializedName("koi_disposition") val koiDisposition: String? = null,
    @SerializedName("koi_pdisposition") val koiPdisposition: String? = null,
    @SerializedName("koi_score") val koiScore: Double? = null,
    @SerializedName("koi_period") val koiPeriod: Double? = null,
    @SerializedName("koi_duration") val koiDuration: Double? = null,
    @SerializedName("koi_depth") val koiDepth: Double? = null,
    @SerializedName("koi_prad") val koiPrad: Double? = null,
    @SerializedName("koi_insol") val koiInsol: Double? = null,
    @SerializedName("koi_teq") val koiTeq: Double? = null,
    @SerializedName("koi_steff") val koiSteff: Double? = null,
    @SerializedName("koi_srad") val koiSrad: Double? = null,
    @SerializedName("koi_kepmag") val koiKepmag: Double? = null
) {
    val koiKepMag: Double? get() = koiKepmag
}

data class K2CandidateDto(
    @SerializedName("epic_candname") val epicCandName: String? = null,
    @SerializedName("epic_name") val epicName: String? = null,
    @SerializedName("k2c_disp") val k2cDisp: String? = null,
    @SerializedName("pl_orbper") val plOrbPer: Double? = null,
    @SerializedName("pl_trandur") val plTranDur: Double? = null,
    @SerializedName("pl_trandep") val plTranDep: Double? = null,
    @SerializedName("pl_rade") val plRadE: Double? = null,
    @SerializedName("pl_insol") val plInsol: Double? = null,
    @SerializedName("pl_eqt") val plEqt: Double? = null,
    @SerializedName("st_optmag") val stOptmag: Double? = null,
    @SerializedName("st_teff") val stTeff: Double? = null,
    @SerializedName("st_rad") val stRad: Double? = null
) {
    val stOptMag: Double? get() = stOptmag
}

data class ConfirmedExoplanetDto(
    @SerializedName("pl_name") val plName: String? = null,
    @SerializedName("hostname") val hostName: String? = null,
    @SerializedName("hd_name") val hdName: String? = null,
    @SerializedName("hip_name") val hipName: String? = null,
    @SerializedName("discoverymethod") val discoveryMethod: String? = null,
    @SerializedName("disc_year") val discYear: Int? = null,
    @SerializedName("disc_facility") val discFacility: String? = null,
    @SerializedName("pl_orbper") val plOrbPer: Double? = null,
    @SerializedName("pl_trandur") val plTranDur: Double? = null,
    @SerializedName("pl_trandep") val plTranDep: Double? = null,
    @SerializedName("pl_rade") val plRadE: Double? = null,
    @SerializedName("pl_bmasse") val plBmassE: Double? = null,
    @SerializedName("pl_bmassprov") val plBmassProv: String? = null,
    @SerializedName("pl_bmasseerr1") val plBmassEErr1: Double? = null,
    @SerializedName("pl_bmasseerr2") val plBmassEErr2: Double? = null,
    @SerializedName("pl_insol") val plInsol: Double? = null,
    @SerializedName("pl_eqt") val plEqt: Double? = null,
    @SerializedName("st_teff") val stTeff: Double? = null,
    @SerializedName("st_rad") val stRad: Double? = null,
    @SerializedName("sy_vmag") val syVmag: Double? = null,
    @SerializedName("sy_dist") val syDist: Double? = null,
    @SerializedName("sy_jmag") val syJmag: Double? = null,
    @SerializedName("sy_kmag") val syKmag: Double? = null,
    @SerializedName("tic_id") val ticId: String? = null,
    @SerializedName("sy_tmag") val syTmag: Double? = null,
    @SerializedName("cb_flag") val circumbinaryFlag: Int? = null,
    @SerializedName("disc_refname") val discoveryReference: String? = null,
    @SerializedName("pl_orbper_reflink") val periodReference: String? = null,
    @SerializedName("pl_trandur_reflink") val durationReference: String? = null,
    @SerializedName("pl_trandep_reflink") val depthReference: String? = null,
    @SerializedName("pl_rade_reflink") val radiusReference: String? = null,
    @SerializedName("pl_bmasse_reflink") val massReference: String? = null,
    @SerializedName("pl_eqt_reflink") val equilibriumTempReference: String? = null,
    @SerializedName("pl_insol_reflink") val insolationReference: String? = null,
    @SerializedName("sy_tmag_reflink") val tessMagnitudeReference: String? = null,
    @SerializedName("sy_dist_reflink") val distanceReference: String? = null,
    @SerializedName("st_teff_reflink") val stellarTeffReference: String? = null,
    @SerializedName("st_rad_reflink") val stellarRadiusReference: String? = null,
    @SerializedName("pl_eqterr1") val eqTemperatureErrorPlus: Double? = null,
    @SerializedName("pl_eqterr2") val eqTemperatureErrorMinus: Double? = null,
    @SerializedName("pl_eqtlim") val eqTemperatureLimit: Int? = null,
    @SerializedName("pl_tranmid") val transitMidpointBjd: Double? = null,
    @SerializedName("pl_tranmid_systemref") val transitMidpointFrame: String? = null,
    @SerializedName("pl_orbpererr1") val periodErrorPlus: Double? = null,
    @SerializedName("pl_orbpererr2") val periodErrorMinus: Double? = null,
    @SerializedName("pl_tranmiderr1") val epochErrorPlus: Double? = null,
    @SerializedName("pl_tranmiderr2") val epochErrorMinus: Double? = null,
    @SerializedName("pl_tranmid_reflink") val transitMidpointReference: String? = null,
    @SerializedName("pl_orbperlim") val periodLimit: Int? = null,
    @SerializedName("pl_tranmidlim") val epochLimit: Int? = null
) {
    val physicalMassEarth: Double? get() = plBmassE?.takeIf { it.isFinite() && it > 0.0 && plBmassProv?.trim()?.equals("Mass", ignoreCase = true) == true }
}

data class StellarHostDto(
    @SerializedName("hostname") val hostName: String? = null,
    @SerializedName("hd_name") val hdName: String? = null,
    @SerializedName("hip_name") val hipName: String? = null,
    @SerializedName("gaia_id") val gaiaId: String? = null,
    @SerializedName("ra") val ra: Double? = null,
    @SerializedName("dec") val dec: Double? = null,
    @SerializedName("sy_tmag") val syTmag: Double? = null,
    @SerializedName("st_teff") val stTeff: Double? = null,
    @SerializedName("st_rad") val stRad: Double? = null,
    @SerializedName("st_mass") val stMass: Double? = null,
    @SerializedName("st_lum") val stLum: Double? = null,
    @SerializedName("sy_dist") val syDist: Double? = null
) {
    val luminositySolar: Double? get() = stLum?.let { Math.pow(10.0, it) }?.takeIf { it.isFinite() && it > 0.0 }
}

data class PubMedESearchResult(
    @SerializedName("count") val count: String? = null,
    @SerializedName("retmax") val retmax: String? = null,
    @SerializedName("retstart") val retstart: String? = null,
    @SerializedName("idlist") val idList: List<String> = emptyList()
)

data class PubMedESearchResponse(
    @SerializedName("esearchresult") val esearchResult: PubMedESearchResult? = null
)

data class PubMedESummaryResponse(
    @SerializedName("result") val result: Map<String, Any> = emptyMap()
)


data class NasaArchiveCountDto(@SerializedName("total_rows") val totalRows: Int? = null)
