package com.fourat.masar.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fourat.masar.core.data.repo.SettingsRepository
import com.fourat.masar.core.designsystem.component.CircleIconButton
import com.fourat.masar.core.designsystem.theme.MasarTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * What Masar does with location and health data. Health Connect opens this screen when the user
 * asks why Masar wants access (the "privacy policy" link in its permission sheet).
 */
@AndroidEntryPoint
class PrivacyActivity : AppCompatActivity() { // AppCompat, for the language chosen in the app on Android 12 and lower
    @Inject lateinit var settings: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val s by settings.settings.collectAsStateWithLifecycle(null)
            val current = s ?: return@setContent
            BarsFollowTheme(current.theme)
            MasarTheme(themeMode = current.theme, units = current.units) { PrivacyScreen(onBack = ::finish) }
        }
    }
}

@Composable
private fun PrivacyScreen(onBack: () -> Unit) {
    val c = MasarTheme.colors
    Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding()) {
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.privacy_back), onBack)
            Spacer(Modifier.width(14.dp))
            Text(
                stringResource(R.string.privacy_title),
                style = MaterialTheme.typography.headlineMedium,
                color = c.onBackground,
                modifier = Modifier.semantics { heading() },
            )
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Section(R.string.privacy_location_title, R.string.privacy_location_body)
            Section(R.string.privacy_health_title, R.string.privacy_health_body)
            Section(R.string.privacy_sharing_title, R.string.privacy_sharing_body)
            Section(R.string.privacy_delete_title, R.string.privacy_delete_body)
        }
    }
}

@Composable
private fun Section(title: Int, body: Int) {
    val c = MasarTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = c.onBackground, modifier = Modifier.semantics { heading() })
        Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceMuted)
    }
}
