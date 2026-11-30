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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.latent.ui.theme.LatentColors
import com.example.latent.ui.theme.LatentTheme
import com.example.latent.widget.EXTRA_LATENT_TAB

class MainActivity : ComponentActivity() {
    private var requestedTab by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedTab = intent?.getIntExtra(EXTRA_LATENT_TAB, 0) ?: 0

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
                    MainNavigation(requestedTab = requestedTab)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra(EXTRA_LATENT_TAB)) {
            requestedTab = intent.getIntExtra(EXTRA_LATENT_TAB, 0)
        }
    }
}
