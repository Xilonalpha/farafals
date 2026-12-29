package com.synthesis.data.billing

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.synthesis.ui.i18n.trNow
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

enum class BillingConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

data class PlayProductDetails(
    val productId: String,
    val title: String,
    val description: String,
    val formattedPrice: String,
    val billingPeriod: String,
    val hasFreeTrial: Boolean = false,
    val isLoadedFromPlay: Boolean = false,
    val freeTrialDurationLabel: String? = null,
    val priceAmountMicros: Long = 0L,
    val priceCurrencyCode: String = ""
) {
    /**
     * Formats the per-month equivalent for a yearly subscription using the exact
     * localized currency returned by Google Play (never hardcodes EUR for non-EUR locales).
     */
    fun formattedMonthlyEquivalent(): String? {
        if (!isLoadedFromPlay || priceAmountMicros <= 0L || priceCurrencyCode.isBlank()) return null
        return try {
            val monthlyAmount = (priceAmountMicros / 1_000_000.0) / 12.0
            val formatter = NumberFormat.getCurrencyInstance(Locale.getDefault()).apply {
                currency = Currency.getInstance(priceCurrencyCode)
                maximumFractionDigits = 2
                minimumFractionDigits = 2
            }
            formatter.format(monthlyAmount)
        } catch (_: Exception) {
            null
        }
    }
}

sealed class PurchaseVerificationResult {
    data class Success(val purchaseToken: String, val orderId: String, val productId: String) : PurchaseVerificationResult()
    data class Pending(val message: String) : PurchaseVerificationResult()
    data class Failed(val error: String) : PurchaseVerificationResult()
}

/**
 * Distinguishes a verified Google Play response (including an empty active list when a subscription
 * expired or was revoked) from a transient disconnect/network/service error.
 */
sealed interface PurchasesQueryResult {
    data class Success(val purchases: List<Purchase>) : PurchasesQueryResult
    data class TemporaryError(val responseCode: Int, val message: String) : PurchasesQueryResult
}

/**
 * Production-ready Google Play Billing Integration Service (Billing Library v8.3.0).
 * - Thread-safe BillingClient lifecycle with coalesced reconnect callbacks (no hung spinners).
 * - Dynamic subscription offer & pricing phase retrieval (localized currency + real trial eligibility).
 * - Mandatory Google Play purchase acknowledgment verified BEFORE granting entitlement.
 * - Automatic ITEM_ALREADY_OWNED reconciliation and active subscription restoration.
 */
@Singleton
class PlayBillingService @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "PlayBillingService"
        const val SKU_MONTHLY = "synthesis_pro_monthly_499"
        const val SKU_YEARLY = "synthesis_pro_yearly_3999"
        val VALID_SUBSCRIPTION_SKUS: Set<String> = setOf(SKU_MONTHLY, SKU_YEARLY)

        internal fun formatIsoTrialPeriod(isoPeriod: String?): String? {
            if (isoPeriod.isNullOrBlank()) return null
            val match = Regex("^P(\\d+)([DWMY])$", RegexOption.IGNORE_CASE).matchEntire(isoPeriod.trim())
                ?: return null
            val count = match.groupValues[1].toIntOrNull() ?: return null
            if (count <= 0) return null
            return when (match.groupValues[2].uppercase(Locale.US)) {
                "D" -> if (count == 1) "1 zi" else "$count zile"
                "W" -> if (count == 1) "7 zile" else "$count săptămâni"
                "M" -> if (count == 1) "1 lună" else "$count luni"
                "Y" -> if (count == 1) "1 an" else "$count ani"
                else -> null
            }
        }

        internal fun formatBillingPeriodAndRecurrence(
            isoPeriod: String?,
            recurrenceMode: Int,
            cycleCount: Int
        ): String {
            val baseLabel = formatIsoTrialPeriod(isoPeriod)?.replaceFirstChar { it.uppercase(Locale.ROOT) }
                ?: isoPeriod?.takeIf { it.isNotBlank() }
                ?: "Ciclu nedefinit"
            return when (recurrenceMode) {
                ProductDetails.RecurrenceMode.INFINITE_RECURRING -> "$baseLabel (Reînnoire automată)"
                ProductDetails.RecurrenceMode.FINITE_RECURRING -> "$baseLabel (${cycleCount.coerceAtLeast(1)} cicluri)"
                ProductDetails.RecurrenceMode.NON_RECURRING -> "$baseLabel (Preplătit)"
                else -> baseLabel
            }
        }

        internal fun mapPricingPhaseContract(
            productId: String,
            title: String,
            description: String,
            phases: List<Triple<Long, String, Triple<String, String, Pair<Int, Int>>>>
        ): PlayProductDetails? {
            // Triple: priceAmountMicros, formattedPrice, Triple(priceCurrencyCode, isoBillingPeriod, Pair(recurrenceMode, cycleCount))
            if (phases.isEmpty()) return null
            val freeTrialPhase = phases.firstOrNull { it.first == 0L }
            val paidPhases = phases.filter { it.first > 0L }
            val primaryPaidPhase = paidPhases.lastOrNull() ?: phases.last()
            val formattedPrice = primaryPaidPhase.second.trim()
            if (formattedPrice.isBlank() || (primaryPaidPhase.first <= 0L && paidPhases.isEmpty())) {
                return null
            }
            val isoPeriod = primaryPaidPhase.third.second
            val recurrenceMode = primaryPaidPhase.third.third.first
            val cycleCount = primaryPaidPhase.third.third.second
            val billingPeriod = formatBillingPeriodAndRecurrence(isoPeriod, recurrenceMode, cycleCount)

            return PlayProductDetails(
                productId = productId,
                title = title,
                description = description,
                formattedPrice = formattedPrice,
                billingPeriod = billingPeriod,
                hasFreeTrial = freeTrialPhase != null,
                isLoadedFromPlay = true,
                freeTrialDurationLabel = formatIsoTrialPeriod(freeTrialPhase?.third?.second),
                priceAmountMicros = primaryPaidPhase.first,
                priceCurrencyCode = primaryPaidPhase.third.first
            )
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val connectionLock = Any()
    private val pendingConnectionCallbacks = mutableListOf<(Boolean, String?) -> Unit>()
    private var isConnecting = false

    private val _connectionState = MutableStateFlow(BillingConnectionState.DISCONNECTED)
    val connectionState: StateFlow<BillingConnectionState> = _connectionState.asStateFlow()

    // Empty until Google Play confirms live localized prices & offer eligibility (no hardcoded EUR offers)
    private val _availableProducts = MutableStateFlow<List<PlayProductDetails>>(emptyList())
    val availableProducts: StateFlow<List<PlayProductDetails>> = _availableProducts.asStateFlow()

    private val _activePurchase = MutableStateFlow<PurchaseVerificationResult.Success?>(null)
    val activePurchase: StateFlow<PurchaseVerificationResult.Success?> = _activePurchase.asStateFlow()

    private val cachedProductDetails = ConcurrentHashMap<String, ProductDetails>()
    @Volatile
    private var pendingPurchaseCallback: ((PurchaseVerificationResult) -> Unit)? = null
    private var billingClient: BillingClient? = null

    private val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult, purchases ->
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (!purchases.isNullOrEmpty()) {
                    for (purchase in purchases) {
                        handlePurchase(purchase, notifyPendingCallback = true)
                    }
                } else {
                    deliverPendingPurchaseResult(
                        PurchaseVerificationResult.Failed(trNow("Google Play nu a returnat detalii despre achiziție."))
                    )
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                Log.i(TAG, "Purchase canceled by user")
                deliverPendingPurchaseResult(
                    PurchaseVerificationResult.Failed(trNow("Tranzacția a fost anulată de utilizator."))
                )
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                Log.i(TAG, "Subscription already owned; reconciling active purchases from Google Play")
                reconcileAlreadyOwnedSubscription()
            }
            else -> {
                val errorMsg = trNow("Eroare Google Play: ${billingResult.debugMessage} (cod: ${billingResult.responseCode})")
                Log.e(TAG, errorMsg)
                deliverPendingPurchaseResult(PurchaseVerificationResult.Failed(errorMsg))
            }
        }
    }

    init {
        try {
            billingClient = BillingClient.newBuilder(context)
                .setListener(purchasesUpdatedListener)
                .enablePendingPurchases(
                    PendingPurchasesParams.newBuilder()
                        .enableOneTimeProducts()
                        .enablePrepaidPlans()
                        .build()
                )
                .build()
            startConnection()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize BillingClient", e)
            _connectionState.value = BillingConnectionState.ERROR
        }
    }

    fun isBillingClientReady(): Boolean = billingClient?.isReady == true

    /**
     * Backward-compatible overload invoked when caller only cares about success.
     */
    fun startConnection(onReady: (() -> Unit)? = null) {
        startConnectionWithStatus { connected, _ ->
            if (connected) onReady?.invoke()
        }
    }

    /**
     * Connects to Google Play Billing and ALWAYS invokes [onResult] (on both success and failure),
     * coalescing concurrent callers so BillingClient.startConnection is never raced.
     */
    fun startConnectionWithStatus(onResult: ((connected: Boolean, errorMessage: String?) -> Unit)? = null) {
        val client = billingClient
        if (client == null) {
            _connectionState.value = BillingConnectionState.ERROR
            onResult?.invoke(false, "Google Play BillingClient indisponibil pe acest dispozitiv.")
            return
        }
        if (client.isReady) {
            _connectionState.value = BillingConnectionState.CONNECTED
            onResult?.invoke(true, null)
            return
        }

        val shouldStart: Boolean
        synchronized(connectionLock) {
            if (onResult != null) {
                pendingConnectionCallbacks.add(onResult)
            }
            if (isConnecting) {
                shouldStart = false
            } else {
                isConnecting = true
                shouldStart = true
            }
        }

        if (!shouldStart) return

        _connectionState.value = BillingConnectionState.CONNECTING
        try {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    val connected = billingResult.responseCode == BillingClient.BillingResponseCode.OK
                    val errorMsg = if (connected) {
                        null
                    } else {
                        "${billingResult.debugMessage} (cod ${billingResult.responseCode})"
                    }
                    if (connected) {
                        Log.i(TAG, "BillingClient connected successfully")
                        _connectionState.value = BillingConnectionState.CONNECTED
                        querySubscriptionProducts()
                        queryExistingPurchasesWithStatus { }
                    } else {
                        Log.w(TAG, "Billing setup failed: $errorMsg")
                        _connectionState.value = BillingConnectionState.ERROR
                    }
                    drainConnectionCallbacks(connected, errorMsg)
                }

                override fun onBillingServiceDisconnected() {
                    Log.w(TAG, "Billing service disconnected. Will attempt reconnect on next request.")
                    _connectionState.value = BillingConnectionState.DISCONNECTED
                    drainConnectionCallbacks(false, "Serviciul Google Play Billing s-a deconectat.")
                }
            })
        } catch (e: Exception) {
            Log.e(TAG, "Exception starting BillingClient connection", e)
            _connectionState.value = BillingConnectionState.ERROR
            drainConnectionCallbacks(false, e.message ?: "Eroare la conectarea Google Play Billing.")
        }
    }

    private fun drainConnectionCallbacks(connected: Boolean, errorMessage: String?) {
        val callbacks: List<(Boolean, String?) -> Unit>
        synchronized(connectionLock) {
            isConnecting = false
            callbacks = pendingConnectionCallbacks.toList()
            pendingConnectionCallbacks.clear()
        }
        for (cb in callbacks) {
            cb(connected, errorMessage)
        }
    }

    /**
     * Ensures Play Billing is connected and live product offers are fetched when the paywall opens.
     */
    fun ensureProductsLoaded(onComplete: ((Boolean) -> Unit)? = null) {
        if (cachedProductDetails.size >= VALID_SUBSCRIPTION_SKUS.size && isBillingClientReady()) {
            onComplete?.invoke(true)
            return
        }
        startConnectionWithStatus { connected, _ ->
            if (!connected) {
                onComplete?.invoke(false)
            } else {
                querySubscriptionProducts(onComplete)
            }
        }
    }

    fun querySubscriptionProducts(onComplete: ((Boolean) -> Unit)? = null) {
        val client = billingClient
        if (client == null || !client.isReady) {
            onComplete?.invoke(false)
            return
        }

        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(SKU_MONTHLY)
                .setProductType(BillingClient.ProductType.SUBS)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(SKU_YEARLY)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        )

        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        client.queryProductDetailsAsync(params) { billingResult, queryProductDetailsResult ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val productDetailsList = queryProductDetailsResult.productDetailsList
                if (queryProductDetailsResult.unfetchedProductList.isNotEmpty()) {
                    Log.w(TAG, "Unfetched Play products: ${queryProductDetailsResult.unfetchedProductList.map { it.productId }}")
                }
                val list = mutableListOf<PlayProductDetails>()
                for (pd in productDetailsList) {
                    val subOffers = pd.subscriptionOfferDetails.orEmpty()
                    val preferredOffer = selectPreferredOffer(subOffers)
                    val phaseList = preferredOffer?.pricingPhases?.pricingPhaseList.orEmpty().map { phase ->
                        Triple(
                            phase.priceAmountMicros,
                            phase.formattedPrice,
                            Triple(
                                phase.priceCurrencyCode,
                                phase.billingPeriod,
                                Pair(phase.recurrenceMode, phase.billingCycleCount)
                            )
                        )
                    }
                    val mapped = mapPricingPhaseContract(
                        productId = pd.productId,
                        title = pd.title,
                        description = pd.description,
                        phases = phaseList
                    )
                    if (mapped != null) {
                        cachedProductDetails[pd.productId] = pd
                        list.add(mapped)
                    } else {
                        cachedProductDetails.remove(pd.productId)
                        Log.w(TAG, "Product ${pd.productId} has no valid Play subscription offer/pricing phase.")
                    }
                }
                _availableProducts.value = list
                onComplete?.invoke(list.isNotEmpty())
            } else {
                Log.w(TAG, "queryProductDetails failed: ${billingResult.debugMessage} (code=${billingResult.responseCode})")
                onComplete?.invoke(false)
            }
        }
    }

    fun launchBillingFlow(
        activity: Activity,
        productId: String,
        onResult: (PurchaseVerificationResult) -> Unit
    ) {
        if (productId !in VALID_SUBSCRIPTION_SKUS) {
            onResult(PurchaseVerificationResult.Failed(trNow("Produs de abonament invalid: $productId")))
            return
        }

        val client = billingClient
        val cachedDetails = cachedProductDetails[productId]
        if (client != null && client.isReady && cachedDetails != null) {
            launchBillingFlowWithDetails(activity, client, cachedDetails, onResult)
            return
        }

        // Automatically reconnect and refresh products before giving up
        startConnectionWithStatus { connected, errorMessage ->
            if (!connected) {
                onResult(
                    PurchaseVerificationResult.Failed(
                        trNow("Google Play Billing nu este conectat${errorMessage?.let { ": $it" } ?: ""}. Verifică conexiunea Google Play.")
                    )
                )
                return@startConnectionWithStatus
            }
            val readyClient = billingClient
            val existing = cachedProductDetails[productId]
            if (readyClient != null && readyClient.isReady && existing != null) {
                launchBillingFlowWithDetails(activity, readyClient, existing, onResult)
                return@startConnectionWithStatus
            }
            querySubscriptionProducts { loaded ->
                val activeClient = billingClient
                val freshDetails = cachedProductDetails[productId]
                if (loaded && activeClient != null && activeClient.isReady && freshDetails != null) {
                    launchBillingFlowWithDetails(activity, activeClient, freshDetails, onResult)
                } else {
                    onResult(
                        PurchaseVerificationResult.Failed(
                            trNow("Oferta '$productId' nu este disponibilă încă în Google Play Console sau dispozitivul nu are acces la Play Store.")
                        )
                    )
                }
            }
        }
    }

    private fun selectPreferredOffer(
        subOffers: List<ProductDetails.SubscriptionOfferDetails>
    ): ProductDetails.SubscriptionOfferDetails? {
        val validOffers = subOffers.filter { offer ->
            offer.pricingPhases.pricingPhaseList.any { it.priceAmountMicros > 0L && it.formattedPrice.isNotBlank() }
        }
        return validOffers.firstOrNull { offer ->
            offer.pricingPhases.pricingPhaseList.any { it.priceAmountMicros == 0L }
        } ?: validOffers.firstOrNull()
    }

    private fun launchBillingFlowWithDetails(
        activity: Activity,
        client: BillingClient,
        productDetails: ProductDetails,
        onResult: (PurchaseVerificationResult) -> Unit
    ) {
        val selectedOffer = selectPreferredOffer(productDetails.subscriptionOfferDetails.orEmpty())
        val offerToken = selectedOffer?.offerToken

        if (offerToken.isNullOrBlank()) {
            val error = trNow("Abonamentul '${productDetails.productId}' nu are un plan de bază activ în Google Play Console.")
            Log.e(TAG, error)
            onResult(PurchaseVerificationResult.Failed(error))
            return
        }

        val productDetailsParamsList = listOf(
            BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(productDetails)
                .setOfferToken(offerToken)
                .build()
        )

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(productDetailsParamsList)
            .build()

        mainHandler.post {
            if (activity.isFinishing || activity.isDestroyed) {
                onResult(PurchaseVerificationResult.Failed(trNow("Ecranul s-a închis înainte de lansarea Google Play Billing.")))
                return@post
            }
            pendingPurchaseCallback = onResult
            val billingResult = client.launchBillingFlow(activity, flowParams)
            when (billingResult.responseCode) {
                BillingClient.BillingResponseCode.OK -> {
                    // Result will arrive via purchasesUpdatedListener
                }
                BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                    reconcileAlreadyOwnedSubscription()
                }
                else -> {
                    val error = trNow("Nu s-a putut deschide Google Play Billing: ${billingResult.debugMessage} (cod: ${billingResult.responseCode})")
                    Log.e(TAG, error)
                    deliverPendingPurchaseResult(PurchaseVerificationResult.Failed(error))
                }
            }
        }
    }

    private fun reconcileAlreadyOwnedSubscription() {
        queryExistingPurchasesWithStatus { queryResult ->
            when (queryResult) {
                is PurchasesQueryResult.Success -> {
                    val active = queryResult.purchases.firstOrNull()
                    if (active != null) {
                        val productId = active.products.firstOrNull { it in VALID_SUBSCRIPTION_SKUS }
                        if (productId != null) {
                            handlePurchase(active, notifyPendingCallback = true)
                            return@queryExistingPurchasesWithStatus
                        }
                    }
                    deliverPendingPurchaseResult(
                        PurchaseVerificationResult.Failed(trNow("Abonamentul figurează deja pe acest cont Google Play. Apasă «Restaurează Achizițiile»."))
                    )
                }
                is PurchasesQueryResult.TemporaryError -> {
                    deliverPendingPurchaseResult(
                        PurchaseVerificationResult.Failed(trNow("Abonamentul există deja, dar nu a putut fi sincronizat (${queryResult.message})."))
                    )
                }
            }
        }
    }

    private fun deliverPendingPurchaseResult(result: PurchaseVerificationResult) {
        val cb = pendingPurchaseCallback
        pendingPurchaseCallback = null
        cb?.invoke(result)
    }

    fun handlePurchase(purchase: Purchase, notifyPendingCallback: Boolean = true) {
        if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
            val productId = purchase.products.firstOrNull { it in VALID_SUBSCRIPTION_SKUS }
            if (productId == null) {
                val unknownError = "Unrecognized subscription SKU(s): ${purchase.products}"
                Log.w(TAG, unknownError)
                if (notifyPendingCallback) {
                    deliverPendingPurchaseResult(PurchaseVerificationResult.Failed(unknownError))
                }
                return
            }
            val token = purchase.purchaseToken
            val orderId = purchase.orderId ?: "Google Play Verified"
            val successResult = PurchaseVerificationResult.Success(
                purchaseToken = token,
                orderId = orderId,
                productId = productId
            )

            // Mandatory Google Play acknowledgment: unacknowledged subscriptions are refunded after 3 days.
            if (!purchase.isAcknowledged) {
                val client = billingClient
                if (client == null || !client.isReady) {
                    val err = trNow("Achiziția nu a putut fi confirmată (BillingClient deconectat). Se va reîncerca automat.")
                    Log.w(TAG, err)
                    if (notifyPendingCallback) {
                        deliverPendingPurchaseResult(PurchaseVerificationResult.Failed(err))
                    }
                    return
                }
                val ackParams = AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(token)
                    .build()
                client.acknowledgePurchase(ackParams) { ackResult ->
                    if (ackResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        Log.i(TAG, "Purchase acknowledged successfully for $productId")
                        _activePurchase.value = successResult
                        if (notifyPendingCallback) {
                            deliverPendingPurchaseResult(successResult)
                        }
                    } else {
                        val err = trNow("Confirmarea achiziției Google Play a eșuat (cod ${ackResult.responseCode}). Reîncearcă restaurarea.")
                        Log.e(TAG, "Acknowledge failed: ${ackResult.debugMessage} (code=${ackResult.responseCode})")
                        if (notifyPendingCallback) {
                            deliverPendingPurchaseResult(PurchaseVerificationResult.Failed(err))
                        }
                    }
                }
                return
            }

            _activePurchase.value = successResult
            if (notifyPendingCallback) {
                deliverPendingPurchaseResult(successResult)
            }
        } else if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
            val result = PurchaseVerificationResult.Pending(trNow("Plata este în procesare de către Google Play. Accesul se va activa automat la confirmare."))
            if (notifyPendingCallback) {
                deliverPendingPurchaseResult(result)
            }
        }
    }

    fun queryExistingPurchasesWithStatus(onComplete: (PurchasesQueryResult) -> Unit) {
        val client = billingClient
        if (client == null || !client.isReady) {
            onComplete(
                PurchasesQueryResult.TemporaryError(
                    responseCode = BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
                    message = "Google Play BillingClient is not connected."
                )
            )
            return
        }

        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        client.queryPurchasesAsync(params) { billingResult, purchasesList ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val purchased = purchasesList.filter { purchase ->
                    purchase.purchaseState == Purchase.PurchaseState.PURCHASED &&
                        purchase.products.any { it in VALID_SUBSCRIPTION_SKUS }
                }
                val alreadyAck = purchased.filter { it.isAcknowledged }
                val unacknowledged = purchased.filter { !it.isAcknowledged }

                if (unacknowledged.isEmpty()) {
                    val firstAck = alreadyAck.firstOrNull()
                    if (firstAck != null) {
                        val pid = firstAck.products.first { it in VALID_SUBSCRIPTION_SKUS }
                        _activePurchase.value = PurchaseVerificationResult.Success(
                            purchaseToken = firstAck.purchaseToken,
                            orderId = firstAck.orderId ?: "Google Play Verified",
                            productId = pid
                        )
                    } else {
                        _activePurchase.value = null
                    }
                    onComplete(PurchasesQueryResult.Success(alreadyAck))
                    return@queryPurchasesAsync
                }

                // Wait for ALL unacknowledged purchases to finish acknowledging before reporting verified access
                val lock = Any()
                val verifiedUnack = mutableListOf<Purchase>()
                var firstAckErrCode: Int? = null
                var firstAckErrMsg: String? = null
                var remaining = unacknowledged.size

                for (p in unacknowledged) {
                    val ackParams = AcknowledgePurchaseParams.newBuilder()
                        .setPurchaseToken(p.purchaseToken)
                        .build()
                    client.acknowledgePurchase(ackParams) { ackRes ->
                        var doneList: Pair<List<Purchase>, Pair<Int?, String?>>? = null
                        synchronized(lock) {
                            if (ackRes.responseCode == BillingClient.BillingResponseCode.OK) {
                                verifiedUnack.add(p)
                            } else if (firstAckErrCode == null) {
                                firstAckErrCode = ackRes.responseCode
                                firstAckErrMsg = ackRes.debugMessage
                            }
                            remaining -= 1
                            if (remaining == 0) {
                                doneList = Pair((alreadyAck + verifiedUnack).toList(), Pair(firstAckErrCode, firstAckErrMsg))
                            }
                        }
                        doneList?.let { (verifiedAll, errPair) ->
                            val firstVerified = verifiedAll.firstOrNull()
                            if (firstVerified != null) {
                                val pid = firstVerified.products.first { it in VALID_SUBSCRIPTION_SKUS }
                                _activePurchase.value = PurchaseVerificationResult.Success(
                                    purchaseToken = firstVerified.purchaseToken,
                                    orderId = firstVerified.orderId ?: "Google Play Verified",
                                    productId = pid
                                )
                                onComplete(PurchasesQueryResult.Success(verifiedAll))
                            } else {
                                _activePurchase.value = null
                                onComplete(
                                    PurchasesQueryResult.TemporaryError(
                                        responseCode = errPair.first ?: BillingClient.BillingResponseCode.ERROR,
                                        message = "Confirmarea achiziției Google Play a eșuat: ${errPair.second ?: "cod ${errPair.first}"}"
                                    )
                                )
                            }
                        }
                    }
                }
            } else {
                Log.w(TAG, "queryPurchasesAsync error: ${billingResult.debugMessage} (code=${billingResult.responseCode})")
                onComplete(
                    PurchasesQueryResult.TemporaryError(
                        responseCode = billingResult.responseCode,
                        message = billingResult.debugMessage
                    )
                )
            }
        }
    }

    @Deprecated(
        message = "Loses TemporaryError vs empty purchase list distinction; use queryExistingPurchasesWithStatus",
        replaceWith = ReplaceWith("queryExistingPurchasesWithStatus { ... }"),
        level = DeprecationLevel.ERROR
    )
    fun queryExistingPurchases(onComplete: ((List<Purchase>) -> Unit)? = null) {
        queryExistingPurchasesWithStatus { result ->
            when (result) {
                is PurchasesQueryResult.Success -> onComplete?.invoke(result.purchases)
                is PurchasesQueryResult.TemporaryError -> onComplete?.invoke(emptyList())
            }
        }
    }

    /**
     * Client-side receipt pre-validation; cryptographic verification of Google Play receipts
     * requires a backend service calling the Google Play Developer API.
     */
    fun verifyPurchase(
        productId: String,
        purchaseToken: String,
        signature: String?
    ): PurchaseVerificationResult {
        if (purchaseToken.isBlank()) {
            return PurchaseVerificationResult.Failed("Purchase token is missing or malformed.")
        }
        if (productId != SKU_MONTHLY && productId != SKU_YEARLY) {
            return PurchaseVerificationResult.Failed("Unrecognized Product ID: $productId")
        }
        if (signature.isNullOrBlank()) {
            return PurchaseVerificationResult.Failed("Google Play cryptographic signature missing.")
        }
        return PurchaseVerificationResult.Failed("Server-side Google Play Developer API receipt verification required.")
    }

    fun launchPurchaseFlow(
        productId: String,
        onResult: (PurchaseVerificationResult) -> Unit
    ) {
        onResult(
            PurchaseVerificationResult.Failed(
                trNow("Google Play Billing necesită o fereastră activă (Activity) și conexiune Google Play.")
            )
        )
    }
}
