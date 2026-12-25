package org.openhab.habdroid.wear.phone.sync

import android.content.Context
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.openhab.habdroid.wear.phone.data.PhoneCredentialStore
import org.openhab.habdroid.wear.phone.util.AppLog
import org.openhab.habdroid.wear.shared.SupportedLanguages

/**
 * Receives watch-side language changes from the DataLayer listener service and applies them to the
 * phone app, like [ThemeHolder] does for the theme.
 */
object LanguageHolder {
    private const val TAG = "LanguageHolder"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface LanguageHolderEntryPoint {
        fun credentialStore(): PhoneCredentialStore
    }

    fun update(tag: String, context: Context) {
        val wanted = SupportedLanguages.normalize(tag)
        val store = EntryPointAccessors.fromApplication(
            context.applicationContext,
            LanguageHolderEntryPoint::class.java
        ).credentialStore()
        scope.launch {
            if (store.appLanguageState.value == wanted) return@launch
            AppLog.d(TAG, "Watch language changed to '$wanted' — updating phone")
            store.saveAppLanguage(wanted)
        }
    }
}
