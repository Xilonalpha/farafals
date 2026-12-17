package com.synthesis

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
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

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLanguageManager.init(this)
        enableEdgeToEdge()

        requestNotificationPermissions()
        startTrialTickLoop()

        setContent {
            val effectiveLanguage by AppLanguageManager.effectiveLanguage.collectAsState()
            CompositionLocalProvider(LocalAppLanguage provides effectiveLanguage) {
                SynthesisTheme {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        SynthesisNavHost(subscriptionManager = subscriptionManager)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        subscriptionManager.tickUsage()
        subscriptionManager.refreshEntitlements()
    }

    private fun requestNotificationPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }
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
