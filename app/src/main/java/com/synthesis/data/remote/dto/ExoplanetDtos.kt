package com.synthesis.data.remote.dto

import com.google.gson.annotations.SerializedName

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
    @SerializedName("rowupdate") val rowUpdate: String? = null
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
    @SerializedName("tic_id") val ticId: String? = null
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
