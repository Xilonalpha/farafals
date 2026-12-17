package com.synthesis.data.billing

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import com.android.billingclient.api.BillingClient
import com.synthesis.ui.i18n.trNow
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

enum class SubscriptionPlan(val id: String, val title: String, val priceFormatted: String, val period: String) {
    NONE("none", "Versiune Gratuită (Probă Pro 7 zile)", "Gratuit", "7 zile probă Pro"),
    MONTHLY(PlayBillingService.SKU_MONTHLY, "Synthesis Pro Lunar", "Preț dinamic Google Play", "Abonament lunar"),
    YEARLY(PlayBillingService.SKU_YEARLY, "Synthesis Pro Anual (Recomandat)", "Preț dinamic Google Play", "Abonament anual");

    companion object {
        /**
         * Resolves a verified subscription SKU to a [SubscriptionPlan].
         * Returns null for unknown/unrecognized SKUs (never defaults to YEARLY).
         */
        fun fromProductId(productId: String): SubscriptionPlan? = when (productId) {
            PlayBillingService.SKU_MONTHLY -> MONTHLY
            PlayBillingService.SKU_YEARLY -> YEARLY
            else -> null
        }

        fun fromProductIds(productIds: Collection<String>): SubscriptionPlan? =
            productIds.firstNotNullOfOrNull { fromProductId(it) }
    }
}

@Singleton
class SubscriptionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    val playBillingService: PlayBillingService
) {
    private val prefs: SharedPreferences = context.getSharedPreferences("synthesis_billing_prefs", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    companion object {
        const val TRIAL_DURATION_MS = 7L * 24L * 60L * 60L * 1000L // 7 full days Pro trial
        const val MAX_OFFLINE_GRACE_MS = 72L * 60L * 60L * 1000L // 72h offline grace for previously verified Pro
        private const val SECONDS_PER_DAY = 86_400L
        private const val KEY_FIRST_LAUNCH = "key_first_launch_time"
        private const val KEY_ACCUMULATED_USAGE = "key_accumulated_usage_ms"
        private const val KEY_LAST_TICK = "key_last_tick_time"
        private const val KEY_HIGH_WATERMARK_WALL_MS = "key_high_watermark_wall_ms"
        private const val KEY_IS_PRO = "key_is_pro_subscriber"
        private const val KEY_ACTIVE_PLAN = "key_active_plan_id"
        private const val KEY_ORDER_ID = "key_active_order_id"
        private const val KEY_LAST_VERIFIED_MS = "key_last_verified_ms"
    }

    @Volatile
    private var lastElapsedRealtimeMs: Long = SystemClock.elapsedRealtime()

    private val _isPro = MutableStateFlow(isCachedProWithinGrace())
    val isPro: StateFlow<Boolean> = _isPro.asStateFlow()

    private val _activePlan = MutableStateFlow(
        if (_isPro.value) {
            SubscriptionPlan.fromProductId(prefs.getString(KEY_ACTIVE_PLAN, "").orEmpty()) ?: SubscriptionPlan.NONE
        } else {
            SubscriptionPlan.NONE
        }
    )
    val activePlan: StateFlow<SubscriptionPlan> = _activePlan.asStateFlow()

    private val _remainingTrialSeconds = MutableStateFlow(calculateRemainingSeconds())
    val remainingTrialSeconds: StateFlow<Long> = _remainingTrialSeconds.asStateFlow()

    private val _remainingTrialDays = MutableStateFlow(calculateRemainingDays(_remainingTrialSeconds.value))
    val remainingTrialDays: StateFlow<Int> = _remainingTrialDays.asStateFlow()

    /**
     * True while the user has an active Synthesis Pro subscription OR is within the 7-day free Pro trial.
     * Core features (NASA catalogs, Xilon AI, Terra Frontier, Cosmology, Investigations, Archive)
     * remain permanently free even when [hasProAccess] becomes false.
     */
    private val _hasProAccess = MutableStateFlow(!checkIfLocked())
    val hasProAccess: StateFlow<Boolean> = _hasProAccess.asStateFlow()

    /**
     * Legacy alias indicating Pro-only features require a subscription (never locks out the free app).
     */
    private val _isLocked = MutableStateFlow(checkIfLocked())
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    init {
        ensureFirstLaunchInitialized()
        tickUsage()
        observeExternalPurchases()
        observeBillingConnection()
        refreshEntitlements()
    }

    private fun isCachedProWithinGrace(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!prefs.getBoolean(KEY_IS_PRO, false)) return false
        val cachedPlan = SubscriptionPlan.fromProductId(prefs.getString(KEY_ACTIVE_PLAN, "").orEmpty())
            ?: return false
        if (cachedPlan == SubscriptionPlan.NONE) return false
        val lastVerified = prefs.getLong(KEY_LAST_VERIFIED_MS, 0L)
        if (lastVerified <= 0L) return false
        val highWatermark = prefs.getLong(KEY_HIGH_WATERMARK_WALL_MS, nowMs)
        val effectiveNow = maxOf(nowMs, highWatermark)
        return (effectiveNow - lastVerified) in 0L..MAX_OFFLINE_GRACE_MS
    }

    private fun observeBillingConnection() {
        scope.launch {
            playBillingService.connectionState.collect { state ->
                if (state == BillingConnectionState.CONNECTED) {
                    refreshEntitlements()
                }
            }
        }
    }

    private fun observeExternalPurchases() {
        scope.launch {
            playBillingService.activePurchase.collect { purchase ->
                if (purchase != null) {
                    val matchingPlan = SubscriptionPlan.fromProductId(purchase.productId) ?: return@collect
                    activatePro(matchingPlan, purchase.orderId)
                }
            }
        }
    }

    /**
     * Re-validates entitlements directly against Google Play Billing.
     * - Confirmed empty active purchase list -> revokes cached Pro immediately.
     * - Confirmed valid active SKU -> activates/refreshes Pro and verification timestamp.
     * - Transient network/service disconnect -> keeps previously verified Pro only within [MAX_OFFLINE_GRACE_MS].
     * Always dispatches [onComplete] on the Main thread (even on connection failure).
     */
    fun refreshEntitlements(onComplete: ((Boolean, String?) -> Unit)? = null) {
        if (!playBillingService.isBillingClientReady()) {
            val withinGrace = isCachedProWithinGrace()
            if (!withinGrace && _isPro.value) {
                revokePro()
            }
            playBillingService.startConnectionWithStatus { connected, errorMessage ->
                if (!connected) {
                    val (active, msg) = applyPurchasesQueryResult(
                        PurchasesQueryResult.TemporaryError(
                            responseCode = BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
                            message = errorMessage ?: "Google Play Billing indisponibil."
                        )
                    )
                    dispatchOnMain { onComplete?.invoke(active, msg) }
                } else {
                    playBillingService.queryExistingPurchasesWithStatus { result ->
                        val (active, msg) = applyPurchasesQueryResult(result)
                        dispatchOnMain { onComplete?.invoke(active, msg) }
                    }
                }
            }
            return
        }

        playBillingService.queryExistingPurchasesWithStatus { result ->
            val (active, msg) = applyPurchasesQueryResult(result)
            dispatchOnMain { onComplete?.invoke(active, msg) }
        }
    }

    private fun dispatchOnMain(block: () -> Unit) {
        scope.launch {
            block()
        }
    }

    /**
     * Deterministic state-transition handler for Play Billing query outcomes (unit-testable).
     */
    internal fun applyPurchasesQueryResult(
        result: PurchasesQueryResult,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<Boolean, String> {
        return when (result) {
            is PurchasesQueryResult.Success -> {
                val matchedPurchase = result.purchases.firstNotNullOfOrNull { p ->
                    val plan = SubscriptionPlan.fromProductIds(p.products)
                    if (plan != null && p.isAcknowledged) Pair(p, plan) else null
                }
                if (matchedPurchase != null) {
                    val (purchase, plan) = matchedPurchase
                    activatePro(plan, purchase.orderId ?: "Google Play Verified", nowMs)
                    Pair(true, trNow("Abonament Google Play verificat activ!"))
                } else if (result.purchases.any { SubscriptionPlan.fromProductIds(it.products) != null && !it.isAcknowledged }) {
                    val stillWithinGrace = isCachedProWithinGrace(nowMs)
                    if (!stillWithinGrace && _isPro.value) {
                        revokePro()
                    }
                    Pair(stillWithinGrace, trNow("Achiziția este în curs de confirmare (acknowledgment) la Google Play."))
                } else {
                    revokePro()
                    Pair(false, trNow("Nu s-au găsit achiziții active pe acest cont Google Play."))
                }
            }
            is PurchasesQueryResult.TemporaryError -> {
                val stillWithinGrace = isCachedProWithinGrace(nowMs)
                if (!stillWithinGrace && _isPro.value) {
                    revokePro()
                }
                val msg = if (stillWithinGrace) {
                    trNow("Google Play indisponibil temporar; se păstrează accesul verificat anterior (perioadă de grație offline).")
                } else {
                    trNow("Google Play indisponibil temporar (${result.message}). Încearcă din nou.")
                }
                Pair(stillWithinGrace, msg)
            }
        }
    }

    private fun ensureFirstLaunchInitialized() {
        if (!prefs.contains(KEY_FIRST_LAUNCH)) {
            val now = System.currentTimeMillis()
            prefs.edit()
                .putLong(KEY_FIRST_LAUNCH, now)
                .putLong(KEY_LAST_TICK, now)
                .putLong(KEY_HIGH_WATERMARK_WALL_MS, now)
                .putLong(KEY_ACCUMULATED_USAGE, 0L)
                .apply()
        }
    }

    /**
     * Advances local trial usage tracking using a monotonic wall-clock high-watermark combined
     * with SystemClock.elapsedRealtime() increments so rolling back the system clock cannot
     * extend or reset the local 7-day preview period.
     */
    fun tickUsage(
        nowWallMs: Long = System.currentTimeMillis(),
        nowElapsedRealtimeMs: Long = SystemClock.elapsedRealtime()
    ) {
        if (_isPro.value) {
            if (!isCachedProWithinGrace(nowWallMs)) {
                revokePro()
            } else {
                _isLocked.value = false
                _hasProAccess.value = true
                _remainingTrialDays.value = 0
                return
            }
        }

        val prevHighWatermark = prefs.getLong(KEY_HIGH_WATERMARK_WALL_MS, nowWallMs)
        val newHighWatermark = maxOf(prevHighWatermark, nowWallMs)
        val lastTick = prefs.getLong(KEY_LAST_TICK, newHighWatermark)
        val wallDelta = (newHighWatermark - lastTick).coerceAtLeast(0L)
        val monotonicDelta = (nowElapsedRealtimeMs - lastElapsedRealtimeMs).coerceAtLeast(0L)
        lastElapsedRealtimeMs = nowElapsedRealtimeMs

        val effectiveDelta = maxOf(wallDelta, monotonicDelta)
        val currentAccumulated = prefs.getLong(KEY_ACCUMULATED_USAGE, 0L) + effectiveDelta

        prefs.edit()
            .putLong(KEY_ACCUMULATED_USAGE, currentAccumulated)
            .putLong(KEY_LAST_TICK, newHighWatermark)
            .putLong(KEY_HIGH_WATERMARK_WALL_MS, newHighWatermark)
            .apply()

        val remaining = calculateRemainingSeconds(newHighWatermark)
        _remainingTrialSeconds.value = remaining
        _remainingTrialDays.value = calculateRemainingDays(remaining)
        val proTrialExpired = remaining <= 0L
        _isLocked.value = proTrialExpired
        _hasProAccess.value = !proTrialExpired
    }

    private fun calculateRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Long {
        if (isCachedProWithinGrace(nowMs)) return Long.MAX_VALUE
        val firstLaunch = prefs.getLong(KEY_FIRST_LAUNCH, nowMs)
        val highWatermark = maxOf(prefs.getLong(KEY_HIGH_WATERMARK_WALL_MS, nowMs), nowMs)
        val wallElapsed = (highWatermark - firstLaunch).coerceAtLeast(0L)
        val monotonicAccumulated = prefs.getLong(KEY_ACCUMULATED_USAGE, 0L).coerceAtLeast(0L)
        val effectiveElapsedMs = maxOf(wallElapsed, monotonicAccumulated)
        val remainingMs = (TRIAL_DURATION_MS - effectiveElapsedMs).coerceAtLeast(0L)
        return remainingMs / 1000L
    }

    private fun calculateRemainingDays(remainingSeconds: Long): Int {
        if (_isPro.value || remainingSeconds == Long.MAX_VALUE) return 0
        if (remainingSeconds <= 0L) return 0
        return ((remainingSeconds + SECONDS_PER_DAY - 1L) / SECONDS_PER_DAY).toInt().coerceIn(1, 7)
    }

    private fun checkIfLocked(): Boolean {
        if (_isPro.value) return false
        return calculateRemainingSeconds() <= 0L
    }

    fun purchaseSubscription(
        plan: SubscriptionPlan,
        activity: Activity? = null,
        onComplete: ((Boolean, String) -> Unit)? = null
    ): Boolean {
        if (plan == SubscriptionPlan.NONE) {
            dispatchOnMain { onComplete?.invoke(false, trNow("Plan de abonament invalid.")) }
            return false
        }
        var success = false

        val handleResult: (PurchaseVerificationResult) -> Unit = { result ->
            when (result) {
                is PurchaseVerificationResult.Success -> {
                    val verifiedPlan = SubscriptionPlan.fromProductId(result.productId)
                    if (verifiedPlan != null) {
                        activatePro(verifiedPlan, result.orderId)
                        success = true
                        dispatchOnMain {
                            onComplete?.invoke(true, trNow("Abonament activat cu succes! Comanda: ${result.orderId}"))
                        }
                    } else {
                        dispatchOnMain {
                            onComplete?.invoke(false, trNow("SKU nerecunoscut: ${result.productId}"))
                        }
                    }
                }
                is PurchaseVerificationResult.Pending -> {
                    dispatchOnMain {
                        onComplete?.invoke(false, result.message)
                    }
                }
                is PurchaseVerificationResult.Failed -> {
                    dispatchOnMain {
                        onComplete?.invoke(false, trNow(result.error))
                    }
                }
            }
        }

        if (activity != null) {
            playBillingService.launchBillingFlow(activity, plan.id, handleResult)
        } else {
            playBillingService.launchPurchaseFlow(plan.id, handleResult)
        }

        return success
    }

    private fun activatePro(
        plan: SubscriptionPlan,
        orderId: String,
        verifiedAtMs: Long = System.currentTimeMillis()
    ) {
        if (plan == SubscriptionPlan.NONE) return
        prefs.edit()
            .putBoolean(KEY_IS_PRO, true)
            .putString(KEY_ACTIVE_PLAN, plan.id)
            .putString(KEY_ORDER_ID, orderId)
            .putLong(KEY_LAST_VERIFIED_MS, verifiedAtMs)
            .apply()
        _isPro.value = true
        _activePlan.value = plan
        _isLocked.value = false
        _hasProAccess.value = true
        _remainingTrialSeconds.value = Long.MAX_VALUE
        _remainingTrialDays.value = 0
    }

    private fun revokePro() {
        prefs.edit()
            .putBoolean(KEY_IS_PRO, false)
            .remove(KEY_ACTIVE_PLAN)
            .remove(KEY_ORDER_ID)
            .remove(KEY_LAST_VERIFIED_MS)
            .apply()
        _isPro.value = false
        _activePlan.value = SubscriptionPlan.NONE
        tickUsage()
    }

    /**
     * Always queries Google Play Billing directly (never short-circuits on local SharedPreferences cache).
     */
    fun restorePurchases(onComplete: ((Boolean, String?) -> Unit)? = null): Boolean {
        refreshEntitlements(onComplete)
        return false
    }
}
