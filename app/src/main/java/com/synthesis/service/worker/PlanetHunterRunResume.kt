package com.synthesis.service.worker

/** Identity gate for actual Android resume entry points. No decision uses the device wall clock. */
internal object PlanetHunterRunResume {
    data class Scope(val token: String, val pair: String, val campaign: String)

    fun accepts(active: Scope?, token: String?, pair: String?, campaign: String?, legacy: Boolean): Boolean =
        active != null && !token.isNullOrEmpty() && active.token == token &&
            active.pair == pair && (active.campaign == campaign || (legacy && campaign == null))
}
