package app.mcreatormobile

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mcreatormobile.ui.AppNavHost
import app.mcreatormobile.ui.theme.MCreatorTheme
import app.mcreatormobile.ui.theme.isDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {
    private val allFilesGranted = mutableStateOf(false)

    private fun refreshAllFilesPermission() {
        allFilesGranted.value = BuildPermission.isGranted()
    }

    private fun openAllFilesSettings() {
        val uri = android.net.Uri.parse("package:$packageName")
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, uri))
        } catch (_: Exception) {
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshAllFilesPermission()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshAllFilesPermission()
        val container = (application as MobileCreatorApp).container

        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle()
            val dark = isDarkTheme(settings.themeMode, isSystemInDarkTheme())
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(
                        Color.argb(0xE6, 0xFF, 0xFF, 0xFF), Color.argb(0x80, 0x1B, 0x1B, 0x1B),
                    ) { dark },
                )
                onDispose { }
            }
            MCreatorTheme(settings) {
                if (!allFilesGranted.value) {
                    AllFilesAccessScreen(onOpenSettings = ::openAllFilesSettings)
                } else {
                    StartupConfigurationGate(container = container) {
                        AppNavHost()
                    }
                }
            }
        }
    }
}

private object BuildPermission {
    fun isGranted(): Boolean = Environment.isExternalStorageManager()
}

@Composable
private fun AllFilesAccessScreen(onOpenSettings: () -> Unit) {
    Scaffold { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    stringResource(R.string.build_allfiles_title),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(R.string.build_allfiles_text),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = onOpenSettings) {
                    Text(stringResource(R.string.build_allfiles_button))
                }
            }
        }
    }
}

/**
 * Runs only after the special all-files permission has been granted. The first launch performs
 * real local preparation and a short minimum 10-second introduction; downloads begin afterwards
 * on the normal setup screen, where their actual progress is shown.
 */
@Composable
private fun StartupConfigurationGate(
    container: AppContainer,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("startup_configuration", android.content.Context.MODE_PRIVATE)
    }
    // Always wait for initialization in this process; only the 10-second intro is first-run only.
    var ready by remember { mutableStateOf(false) }
    var retryKey by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(retryKey) {
        failed = false
        val startedAt = SystemClock.elapsedRealtime()
        try {
            val alreadyPrepared = prefs.getBoolean("prepared_once", false)
            withContext(Dispatchers.IO) {
                container.initializeAfterStoragePermission()
                // CPU ABI selects the Java source; the system locale only controls translated UI text.
                container.systemInfo()
            }
            if (!alreadyPrepared) {
                val remaining = 10_000L - (SystemClock.elapsedRealtime() - startedAt)
                if (remaining > 0) delay(remaining)
            }
            prefs.edit().putBoolean("prepared_once", true).apply()
            ready = true
        } catch (_: Exception) {
            failed = true
        }
    }

    if (ready) {
        content()
    } else {
        Scaffold { padding ->
            Box(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (!failed) CircularProgressIndicator()
                    Text(
                        stringResource(if (failed) R.string.startup_failed else R.string.startup_title),
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        stringResource(
                            R.string.startup_architecture_fmt,
                            container.runtimeArchitecture?.displayName
                                ?: stringResource(R.string.startup_unsupported_architecture),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    if (!failed) {
                        Text(
                            stringResource(R.string.startup_workspace_preparing),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                    } else {
                        Button(onClick = { retryKey++ }) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                }
            }
        }
    }
}
