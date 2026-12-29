package com.synthesis

import android.content.Intent
import com.synthesis.ui.navigation.ScoutNotificationRoute
import kotlinx.coroutines.flow.MutableStateFlow
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.synthesis.data.billing.SubscriptionManager
import com.synthesis.ui.i18n.AppLanguageManager
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.navigation.SynthesisNavHost
import com.synthesis.ui.theme.SynthesisTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var subscriptionManager: SubscriptionManager

    private val scoutTic = MutableStateFlow<String?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLanguageManager.init(this)
        enableEdgeToEdge()
        if (savedInstanceState == null) acceptScoutIntent(intent)

        startTrialTickLoop()

        setContent {
            val effectiveLanguage by AppLanguageManager.effectiveLanguage.collectAsState()
            val target by scoutTic.collectAsState()
            CompositionLocalProvider(LocalAppLanguage provides effectiveLanguage) {
                SynthesisTheme {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        SynthesisNavHost(subscriptionManager = subscriptionManager, scoutTic = target,
                            onScoutTicConsumed = { scoutTic.compareAndSet(it, null) })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptScoutIntent(intent)
    }

    private fun acceptScoutIntent(intent: Intent) {
        ScoutNotificationRoute.parse(intent.getStringExtra(ScoutNotificationRoute.SCREEN_EXTRA),
            intent.getStringExtra(ScoutNotificationRoute.TIC_EXTRA))?.let { scoutTic.value = it }
    }

    override fun onResume() {
        super.onResume()
        subscriptionManager.tickUsage()
        subscriptionManager.refreshEntitlements()
    }

    private fun startTrialTickLoop() {
        lifecycleScope.launch {
            while (isActive) {
                delay(60_000L) // Refresh 7-day Pro trial state once per minute
                subscriptionManager.tickUsage()
            }
        }
    }
}
