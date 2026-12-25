package org.openhab.habdroid.wear.phone.ui

import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.rememberNavController
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.openhab.habdroid.wear.phone.BuildConfig
import org.openhab.habdroid.wear.phone.data.PhoneCredentialStore
import org.openhab.habdroid.wear.phone.sync.WatchSettingsDataItemClient
import org.openhab.habdroid.wear.phone.ui.navigation.AppNavHost
import org.openhab.habdroid.wear.phone.ui.theme.OpenHabWearPhoneTheme
import org.openhab.habdroid.wear.phone.util.AppLanguage
import org.openhab.habdroid.wear.shared.sync.VersionCompat
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var credentialStore: PhoneCredentialStore

    @Inject
    lateinit var watchSettingsClient: WatchSettingsDataItemClient

    /** The language this activity was created with; a different stored language needs a restart (before Android 13). */
    private var shownLanguage = ""

    private val appUpdateManager by lazy { AppUpdateManagerFactory.create(this) }

    private val updateLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        // If the user cancels or the update fails, re-check on next resume
        if (result.resultCode != RESULT_OK) {
            // User declined — we'll re-prompt on next onResume
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        shownLanguage = AppLanguage.current(this)
        syncLanguageChangedBySystem()
        observeLanguage()

        setContent {
            val currentTheme by credentialStore.selectedThemeState.collectAsState()

            OpenHabWearPhoneTheme(accentName = currentTheme) {
                val navController = rememberNavController()
                AppNavHost(navController = navController)
            }
        }
    }

    /**
     * On Android 13+ the user can change the language in the system "App languages" screen. The store
     * follows it, and the watch is told, since the language is one setting for both devices.
     */
    private fun syncLanguageChangedBySystem() {
        if (!credentialStore.refreshAppLanguage()) return
        val tag = credentialStore.appLanguageState.value
        lifecycleScope.launch { watchSettingsClient.writeAppLanguage(tag) }
    }

    /** Before Android 13 nothing restarts the activity when the language changes (picker or watch). */
    private fun observeLanguage() {
        lifecycleScope.launch {
            credentialStore.appLanguageState.collect {
                if (AppLanguage.current(this@MainActivity) != shownLanguage &&
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                ) {
                    recreate()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        checkForAppUpdate()
    }

    /**
     * Checks Play Store for an available update and triggers IMMEDIATE flow
     * if the phone app is a production build with an update available.
     * Dev builds skip this check entirely.
     */
    private fun checkForAppUpdate() {
        // Never block dev builds
        if (VersionCompat.isDevBuild(BuildConfig.VERSION_NAME)) return

        lifecycleScope.launch {
            try {
                val appUpdateInfo = appUpdateManager.appUpdateInfo.await()
                if (appUpdateInfo.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                    appUpdateInfo.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)
                ) {
                    appUpdateManager.startUpdateFlowForResult(
                        appUpdateInfo,
                        updateLauncher,
                        AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()
                    )
                }
                // Also handle the case where an update was already downloaded but not installed
                if (appUpdateInfo.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                    appUpdateManager.startUpdateFlowForResult(
                        appUpdateInfo,
                        updateLauncher,
                        AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()
                    )
                }
            } catch (_: Exception) {
                // Play Store not available or check failed — non-fatal
            }
        }
    }
}
