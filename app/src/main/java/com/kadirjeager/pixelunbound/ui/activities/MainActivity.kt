package com.kadirjeager.pixelunbound.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.kadirjeager.pixelunbound.ui.screens.MainScreen
import com.kadirjeager.pixelunbound.ui.theme.PixelUnboundTheme

/**
 * Main launcher activity hosting the Pixel Unbound Material 3 Compose interface.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            PixelUnboundTheme {
                MainScreen()
            }
        }
    }

}
