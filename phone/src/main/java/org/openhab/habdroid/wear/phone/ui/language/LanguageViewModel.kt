package org.openhab.habdroid.wear.phone.ui.language

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.openhab.habdroid.wear.phone.data.PhoneCredentialStore
import org.openhab.habdroid.wear.phone.sync.WatchSettingsDataItemClient
import org.openhab.habdroid.wear.phone.util.AppLog
import org.openhab.habdroid.wear.shared.SupportedLanguages
import javax.inject.Inject

/**
 * ViewModel for the Language screen and the Language card on Home. The language is one setting for
 * phone and watch; it works without a connected watch.
 */
@HiltViewModel
class LanguageViewModel internal constructor(
    private val credentialStore: PhoneCredentialStore,
    private val watchSettingsClient: WatchSettingsDataItemClient,
    private val publishScope: CoroutineScope
) : ViewModel() {

    @Inject
    constructor(
        credentialStore: PhoneCredentialStore,
        watchSettingsClient: WatchSettingsDataItemClient
    ) : this(credentialStore, watchSettingsClient, PROCESS_SCOPE)

    /** Current language tag; empty = system language. */
    val appLanguage: StateFlow<String> = credentialStore.appLanguageState

    /**
     * Choose the app language ([tag] empty = system language).
     *
     * The watch write runs in a process-wide scope: the screen closes right after the choice (which
     * clears this ViewModel) and on Android 13+ saving restarts the activity, so neither may cancel it.
     * The phone side is saved at once. The write is a no-op while the watch has not synced; the watch
     * then gets the language with the next settings write.
     */
    fun selectLanguage(tag: String) {
        val wanted = SupportedLanguages.normalize(tag)
        publishScope.launch {
            watchSettingsClient.writeAppLanguage(wanted)
                .onFailure { AppLog.w(TAG, "Language not sent to the watch: ${it.message}") }
        }
        credentialStore.saveAppLanguage(wanted)
    }

    private companion object {
        const val TAG = "LanguageViewModel"
        val PROCESS_SCOPE = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
