package org.openhab.habdroid.wear.di

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import org.openhab.habdroid.wear.shared.debug.LogRedaction
import org.openhab.habdroid.wear.BuildConfig
import org.openhab.habdroid.wear.data.api.AuthInterceptor
import org.openhab.habdroid.wear.data.api.CachingDns
import org.openhab.habdroid.wear.data.api.OpenHabApiService
import org.openhab.habdroid.wear.data.repository.CredentialStore
import org.openhab.habdroid.wear.data.repository.NotificationPreferenceStore
import org.openhab.habdroid.wear.data.repository.ThemeStore
import org.openhab.habdroid.wear.data.repository.TilePreferenceStore
import org.openhab.habdroid.wear.data.repository.VoicePreferenceStore
import org.openhab.habdroid.wear.complication.ComplicationPreferenceStore
import org.openhab.habdroid.wear.util.TtsManager
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "openhab_wear_prefs")
private val Context.tileDataStore: DataStore<Preferences> by preferencesDataStore(name = "tile_selection_prefs")
private val Context.complicationDataStore: DataStore<Preferences> by preferencesDataStore(name = "complication_prefs")
private val Context.voiceDataStore: DataStore<Preferences> by preferencesDataStore(name = "voice_prefs")
private val Context.notificationDataStore: DataStore<Preferences> by preferencesDataStore(name = "notification_prefs")

/** Hilt dependency injection module providing app-wide singletons: OkHttpClient, Retrofit, DataStore, API service. */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    /** Process-lifetime scope for work that must outlive a screen or ViewModel. */
    @Provides
    @Singleton
    @Named("appScope")
    fun provideAppScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Provides
    @Singleton
    @Named("credentials")
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> {
        return context.dataStore
    }

    @Provides
    @Singleton
    @Named("tile")
    fun provideTileDataStore(@ApplicationContext context: Context): DataStore<Preferences> {
        return context.tileDataStore
    }

    @Provides
    @Singleton
    fun provideCredentialStore(@Named("credentials") dataStore: DataStore<Preferences>): CredentialStore {
        return CredentialStore(dataStore)
    }

    @Provides
    @Singleton
    fun provideTilePreferenceStore(@Named("tile") dataStore: DataStore<Preferences>): TilePreferenceStore {
        return TilePreferenceStore(dataStore)
    }

    @Provides
    @Singleton
    fun provideThemeStore(@Named("tile") dataStore: DataStore<Preferences>): ThemeStore {
        return ThemeStore(dataStore)
    }

    @Provides
    @Singleton
    @Named("complications")
    fun provideComplicationDataStore(@ApplicationContext context: Context): DataStore<Preferences> {
        return context.complicationDataStore
    }

    @Provides
    @Singleton
    fun provideComplicationPreferenceStore(
        @Named("complications") dataStore: DataStore<Preferences>
    ): ComplicationPreferenceStore {
        return ComplicationPreferenceStore(dataStore)
    }

    @Provides
    @Singleton
    @Named("voice")
    fun provideVoiceDataStore(@ApplicationContext context: Context): DataStore<Preferences> {
        return context.voiceDataStore
    }

    @Provides
    @Singleton
    fun provideVoicePreferenceStore(
        @Named("voice") dataStore: DataStore<Preferences>
    ): VoicePreferenceStore {
        return VoicePreferenceStore(dataStore)
    }

    @Provides
    @Singleton
    @Named("notification")
    fun provideNotificationDataStore(@ApplicationContext context: Context): DataStore<Preferences> {
        return context.notificationDataStore
    }

    @Provides
    @Singleton
    fun provideNotificationPreferenceStore(
        @Named("notification") dataStore: DataStore<Preferences>
    ): NotificationPreferenceStore {
        return NotificationPreferenceStore(dataStore)
    }

    @Provides
    @Singleton
    fun provideTtsManager(@ApplicationContext context: Context): TtsManager {
        return TtsManager(context)
    }

    @Provides
    @Singleton
    fun provideServerTtsPlayer(
        @ApplicationContext context: Context,
        okHttpClient: OkHttpClient
    ): org.openhab.habdroid.wear.util.ServerTtsPlayer {
        return org.openhab.habdroid.wear.util.ServerTtsPlayer(context, okHttpClient)
    }

    @Provides
    @Singleton
    fun provideJson(): Json {
        return Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }
    }

    @Provides
    @Singleton
    @Named("probeClient")
    fun provideProbeClient(cachingDns: CachingDns): OkHttpClient {
        return OkHttpClient.Builder()
            .dns(cachingDns)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    @Named("plainClient")
    fun providePlainClient(cachingDns: CachingDns): OkHttpClient {
        return OkHttpClient.Builder()
            .dns(cachingDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(
        authInterceptor: AuthInterceptor,
        cachingDns: CachingDns,
        serverActivityTracker: org.openhab.habdroid.wear.data.api.ServerActivityTracker
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .dns(cachingDns)
            // First, so the busy state covers the whole request including server selection
            .addInterceptor(org.openhab.habdroid.wear.data.api.ServerActivityInterceptor(serverActivityTracker))
            .addInterceptor(authInterceptor)
            .apply {
                if (BuildConfig.DEBUG) {
                    addInterceptor(
                        HttpLoggingInterceptor { message ->
                            Log.i("OkHttp", LogRedaction.redactApiKey(message))
                        }.apply {
                            level = HttpLoggingInterceptor.Level.HEADERS
                            redactHeader("Authorization")
                            redactHeader("Cookie")
                            redactHeader("Set-Cookie")
                        }
                    )
                }
            }
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient, json: Json): Retrofit {
        // Base URL is dynamic (set per-request via interceptor), placeholder here
        return Retrofit.Builder()
            .baseUrl("https://placeholder.openhab.org/")
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
    }

    @Provides
    @Singleton
    fun provideOpenHabApiService(retrofit: Retrofit): OpenHabApiService {
        return retrofit.create(OpenHabApiService::class.java)
    }
}
