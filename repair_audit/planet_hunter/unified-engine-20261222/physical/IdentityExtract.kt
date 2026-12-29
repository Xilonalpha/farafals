package com.synthesis.service.worker
import com.synthesis.engine.xilon.HunterEphemeris
import com.synthesis.engine.xilon.HunterProduct
import java.security.MessageDigest
internal data class HunterVettingProduct(val product: HunterProduct, val sha: String, val group: String)

internal fun hunterVettingIdentity(fixed: HunterEphemeris, products: List<HunterVettingProduct>): String =
    HunterResumableTransport.sha(buildString {
        append("hunter-vetting-v4-rectangular|${fixed.tic}|${fixed.periodDays}|${fixed.epochBtjd}|${fixed.durationHours}")
        for (item in products)
            append("|${item.group}:${item.product.sector}:${item.product.filename}:${item.sha}")
    }.toByteArray(Charsets.UTF_8))

internal fun hunterOccultationReviewIdentity(fixed: HunterEphemeris, products: List<HunterVettingProduct>,
    primaryPpm: Double, secondaryA: Double?, errorA: Double?, secondaryB: Double?, errorB: Double?): String =
    HunterResumableTransport.sha(buildString {
        append("hunter-occultation-v1|").append(hunterVettingIdentity(fixed, products))
        for (value in listOf(primaryPpm, secondaryA, errorA, secondaryB, errorB)) {
            append('|').append(value?.toBits()?.toString(16) ?: "null")
        }
    }.toByteArray(Charsets.UTF_8))

internal object HunterResumableTransport {
internal fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
