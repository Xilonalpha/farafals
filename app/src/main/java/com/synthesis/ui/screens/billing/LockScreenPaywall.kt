package com.synthesis.ui.screens.billing

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.data.billing.PlayBillingService
import com.synthesis.data.billing.SubscriptionManager
import com.synthesis.data.billing.SubscriptionPlan
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import com.synthesis.ui.theme.*
import kotlin.math.roundToInt

@Composable
fun LockScreenPaywall(
    subscriptionManager: SubscriptionManager,
    onUnlocked: () -> Unit,
    featureTitle: String? = null,
    onContinueFree: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val isPro by subscriptionManager.isPro.collectAsState()
    val remainingTrialDays by subscriptionManager.remainingTrialDays.collectAsState()
    val availableProducts by subscriptionManager.playBillingService.availableProducts.collectAsState()

    // Ensure live Google Play product offers and localized prices are fetched when paywall opens
    LaunchedEffect(Unit) {
        subscriptionManager.playBillingService.ensureProductsLoaded()
    }

    val monthlyProduct = remember(availableProducts) {
        availableProducts.find { it.productId == PlayBillingService.SKU_MONTHLY }
    }
    val yearlyProduct = remember(availableProducts) {
        availableProducts.find { it.productId == PlayBillingService.SKU_YEARLY }
    }
    val isMonthlyLive = monthlyProduct?.isLoadedFromPlay == true && monthlyProduct.formattedPrice.isNotBlank()
    val isYearlyLive = yearlyProduct?.isLoadedFromPlay == true && yearlyProduct.formattedPrice.isNotBlank()
    val monthlyPrice = if (isMonthlyLive) monthlyProduct!!.formattedPrice else "Indisponibil"
    val yearlyPrice = if (isYearlyLive) yearlyProduct!!.formattedPrice else "Indisponibil"

    val yearlySavingsPercent = remember(monthlyProduct, yearlyProduct, isMonthlyLive, isYearlyLive) {
        if (isMonthlyLive &&
            isYearlyLive &&
            monthlyProduct!!.priceAmountMicros > 0L &&
            yearlyProduct!!.priceAmountMicros > 0L &&
            monthlyProduct.priceCurrencyCode == yearlyProduct.priceCurrencyCode
        ) {
            val twelveMonths = monthlyProduct.priceAmountMicros * 12.0
            val pct = ((1.0 - yearlyProduct.priceAmountMicros / twelveMonths) * 100.0).roundToInt()
            if (pct in 1..95) pct else null
        } else {
            null
        }
    }

    val yearlySubtitle = remember(yearlyProduct, isYearlyLive) {
        if (!isYearlyLive) {
            "Oferta anuală Google Play nu a fost încărcată încă. Verifică conexiunea și reîncarcă ofertele."
        } else {
            val prod = yearlyProduct!!
            val monthlyEq = prod.formattedMonthlyEquivalent()
            val trialLabel = prod.freeTrialDurationLabel
            buildString {
                if (monthlyEq != null) {
                    append("Echivalentul a $monthlyEq / lună. ")
                } else {
                    append("Acces complet anual prin Google Play. ")
                }
                if (prod.hasFreeTrial && !trialLabel.isNullOrBlank()) {
                    append("Include $trialLabel probă gratuită prin Google Play pentru conturile eligibile.")
                } else {
                    append("Detaliile de reînnoire sunt confirmate în fereastra Google Play.")
                }
            }
        }
    }

    val monthlySubtitle = remember(monthlyProduct, isMonthlyLive, monthlyPrice) {
        if (!isMonthlyLive) {
            "Oferta lunară Google Play nu a fost încărcată încă. Verifică conexiunea și reîncarcă ofertele."
        } else {
            val prod = monthlyProduct!!
            val trialLabel = prod.freeTrialDurationLabel
            if (prod.hasFreeTrial && !trialLabel.isNullOrBlank()) {
                "Include $trialLabel probă gratuită prin Google Play pentru conturile eligibile, apoi $monthlyPrice / lună."
            } else {
                "Acces complet lunar, fără angajament. Poți anula oricând din Google Play."
            }
        }
    }

    var isProcessing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = onContinueFree != null) {
        onContinueFree?.invoke()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF030508))
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("lock_screen_paywall")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (onContinueFree != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(
                        onClick = onContinueFree,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("paywall_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = tr("Continuă gratuit"),
                            tint = TextSecondary
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(12.dp))
            }

            val badgeColor = when {
                isPro -> AccentGreen
                remainingTrialDays > 0 -> AccentCyan
                else -> AccentAmber
            }
            val badgeLabel = when {
                isPro -> "SYNTHESIS PRO ACTIV"
                remainingTrialDays > 0 -> "PROBĂ PRO ACTIVĂ • $remainingTrialDays ${if (remainingTrialDays == 1) "ZI RĂMASĂ" else "ZILE RĂMASE"}"
                else -> "MODUL SYNTHESIS PRO • PROBĂ 7 ZILE ÎNCHEIATĂ"
            }

            Surface(
                color = badgeColor.copy(alpha = 0.15f),
                shape = RoundedCornerShape(100.dp),
                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isPro) Icons.Default.Verified else Icons.Default.Star,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = badgeLabel,
                        color = badgeColor,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = if (featureTitle != null) "Deblochează $featureTitle" else "Synthesis Pro Observator",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black),
                color = Color.White,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Cataloagele NASA / Kepler / TESS, Xilon AI (BLS), Cosmologia, Terra Frontier și Arhiva locală rămân gratuite permanent. Synthesis Pro deblochează suita completă de observator și fotometrie.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center,
                lineHeight = 21.sp
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Free vs Pro transparent breakdown
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DarkBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "CE INCLUDE SYNTHESIS PRO",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    ProBenefitRow("Control telescop GoTo (NexStar / LX200) & Smart Scope (Seestar / DWARF / Alpaca)")
                    ProBenefitRow("Fotometrie Live, parsare FITS reală & Export oficial ETD / AAVSO / NASA TFOP / PDF")
                    ProBenefitRow("Laborator Avansat: Deep Hunt, Gaia De-Blender, Harmonic Stitcher & Radar GPS Tranzite")
                    ProBenefitRow("Spectroscopie JWST, Asteroseismologie Kepler/TESS, Microlentile OGLE & Exoluni")
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            if (isPro) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = AccentGreen.copy(alpha = 0.14f)),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, AccentGreen),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.Verified,
                            contentDescription = null,
                            tint = AccentGreen,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Abonamentul Synthesis Pro este activ",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Ai acces nelimitat la toate modulele de observator, control hardware și export oficial.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                // PLAN ANUAL (RECOMANDAT)
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(2.dp, AccentGreen),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = AccentGreen.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    if (yearlySavingsPercent != null) "RECOMANDAT • -$yearlySavingsPercent%" else "RECOMANDAT",
                                    color = AccentGreen,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Text(
                                if (isYearlyLive) "$yearlyPrice / an" else "Preț indisponibil",
                                style = MaterialTheme.typography.titleLarge,
                                color = if (isYearlyLive) AccentGreen else AccentAmber,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Synthesis Pro Anual",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            yearlySubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = {
                                isProcessing = true
                                statusMessage = null
                                subscriptionManager.purchaseSubscription(SubscriptionPlan.YEARLY, activity = activity) { success, msg ->
                                    isProcessing = false
                                    if (success) {
                                        onUnlocked()
                                    } else {
                                        statusMessage = msg
                                    }
                                }
                            },
                            enabled = !isProcessing && isYearlyLive,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("btn_subscribe_yearly")
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                when {
                                    isProcessing -> "SE PROCESEAZĂ..."
                                    isYearlyLive -> "ACTIVEAZĂ ANUAL ($yearlyPrice)"
                                    else -> "OFERTĂ ANUALĂ INDISPONIBILĂ"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // PLAN LUNAR
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, DarkBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Synthesis Pro Lunar",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                if (isMonthlyLive) "$monthlyPrice / lună" else "Preț indisponibil",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isMonthlyLive) AccentCyan else AccentAmber,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            monthlySubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        Spacer(modifier = Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = {
                                isProcessing = true
                                statusMessage = null
                                subscriptionManager.purchaseSubscription(SubscriptionPlan.MONTHLY, activity = activity) { success, msg ->
                                    isProcessing = false
                                    if (success) {
                                        onUnlocked()
                                    } else {
                                        statusMessage = msg
                                    }
                                }
                            },
                            enabled = !isProcessing && isMonthlyLive,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan),
                            border = BorderStroke(1.dp, AccentCyan),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("btn_subscribe_monthly")
                        ) {
                            Text(
                                when {
                                    isProcessing -> "SE PROCESEAZĂ..."
                                    isMonthlyLive -> "ACTIVEAZĂ LUNAR ($monthlyPrice)"
                                    else -> "OFERTĂ LUNARĂ INDISPONIBILĂ"
                                },
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (!isMonthlyLive || !isYearlyLive) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        "Cel puțin una dintre ofertele Google Play nu a fost încărcată. Prețurile reale sunt afișate exclusiv din Google Play Billing.",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentAmber,
                        textAlign = TextAlign.Center,
                        lineHeight = 16.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            isProcessing = true
                            statusMessage = null
                            subscriptionManager.playBillingService.ensureProductsLoaded { loaded ->
                                isProcessing = false
                                if (!loaded) {
                                    statusMessage = "Ofertele Google Play nu sunt disponibile momentan."
                                }
                            }
                        },
                        enabled = !isProcessing,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_reload_play_offers")
                    ) {
                        Text("Reîncarcă ofertele Google Play", color = AccentCyan, fontSize = 12.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (onContinueFree != null) {
                TextButton(
                    onClick = onContinueFree,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_continue_free")
                ) {
                    Text(
                        if (isPro) "Înapoi în aplicație" else "Continuă cu versiunea Gratuită",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            TextButton(
                onClick = {
                    isProcessing = true
                    statusMessage = null
                    subscriptionManager.restorePurchases { success, msg ->
                        isProcessing = false
                        if (success) {
                            onUnlocked()
                        } else {
                            statusMessage = msg ?: "Nu s-au găsit abonamente active anterioare."
                        }
                    }
                },
                enabled = !isProcessing,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_restore_purchases")
            ) {
                Text(
                    "Restaurează Achizițiile Google Play",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (statusMessage != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    statusMessage!!,
                    color = AccentAmber,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                "Abonamentele se reînnoiesc automat prin contul tău Google Play. Poți gestiona sau anula oricând din Google Play Store → Plăți și abonamente.",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
                lineHeight = 16.sp
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ProBenefitRow(text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = AccentGreen,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.92f),
            lineHeight = 18.sp
        )
    }
}
