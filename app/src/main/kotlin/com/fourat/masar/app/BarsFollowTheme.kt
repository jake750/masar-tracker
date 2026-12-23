package com.fourat.masar.app

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.fourat.masar.core.model.ThemeMode

/**
 * The clock and battery icons take their colour from the app's own theme. Left to the system one,
 * "Light" on a phone in dark mode drew white icons on paper.
 */
@Composable
internal fun BarsFollowTheme(theme: ThemeMode) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    val dark = if (theme == ThemeMode.SYSTEM) isSystemInDarkTheme() else theme == ThemeMode.DARK
    LaunchedEffect(activity, dark) {
        val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
}
