package com.synthesis.viewmodel.xilon

/** Main-thread ownership of asynchronous photometry publications. A repeat scan of the same TIC
 * intentionally has a different identity, just as a different TCE on that star does. */
internal class XilonPhotometryFence {
    private var current = Any()
    fun renew(): Any = Any().also { current = it }
    fun invalidate() { renew() }
    fun accepts(ticket: Any) = current === ticket
}
