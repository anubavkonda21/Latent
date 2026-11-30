package com.example.latent

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.latent.ui.theme.LatentColors
import com.example.latent.ui.theme.LatentTheme
import com.example.latent.util.ReferralLinks
import com.example.latent.widget.EXTRA_LATENT_TAB

class MainActivity : ComponentActivity() {
    private var requestedTab by mutableIntStateOf(0)
    private var incomingReferralInput by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            LatentTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = LatentColors.Bg,
                ) {
                    MainNavigation(
                        requestedTab = requestedTab,
                        incomingReferralInput = incomingReferralInput,
                        onConsumeReferralInput = { incomingReferralInput = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.hasExtra(EXTRA_LATENT_TAB)) {
            requestedTab = intent.getIntExtra(EXTRA_LATENT_TAB, 0)
        }
        val uri = intent.data
        if (uri != null) {
            val extracted = ReferralLinks.extractReferralCode(uri.toString())
                ?: uri.getQueryParameter("handle")
            if (!extracted.isNullOrBlank()) {
                incomingReferralInput = extracted
                requestedTab = 4 // Open Connect tab
            }
        }
    }
}
