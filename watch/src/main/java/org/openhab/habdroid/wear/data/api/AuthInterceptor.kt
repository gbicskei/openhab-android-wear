package org.openhab.habdroid.wear.data.api

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import org.openhab.habdroid.wear.shared.model.ServerCredentials
import org.openhab.habdroid.wear.util.AppLog
import java.io.IOException
import org.openhab.habdroid.wear.data.repository.CredentialStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OkHttp interceptor that:
 * 1. Replaces the placeholder base URL with the active server URL (selected by [ServerSelector])
 * 2. Adds the appropriate auth header based on which server won the race:
 *    - Local server: Bearer token if API token is set, else Basic Auth with local creds, else no auth
 *    - Cloud server: Basic Auth with cloud credentials
 *
 * On the first request, triggers [ServerSelector.resolveUrl] to race local vs cloud.
 * Subsequent requests use the cached winner. If a request fails before reaching the server
 * (see [shouldFailOver]), the selector is reset and the request is retried once against a new winner.
 */
@Singleton
class AuthInterceptor @Inject constructor(
    private val credentialStore: CredentialStore,
    private val serverSelector: ServerSelector
) : Interceptor {

    private companion object {
        const val TAG = "AuthInterceptor"
        const val PLACEHOLDER_SCHEME = "https"
        const val PLACEHOLDER_HOST = "placeholder.openhab.org"
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        // Only requests built against the Retrofit placeholder base target openHAB.
        // Anything else (e.g. Google TTS) must pass through untouched, without credentials.
        if (!isPlaceholderRequest(chain.request().url)) {
            return chain.proceed(chain.request())
        }

        val cloudCredentials = runBlocking { credentialStore.credentials.first() }
            ?: return chain.proceed(chain.request())

        val originalRequest = chain.request()
        // Use the Happy Eyeballs winner; trigger initial resolution if needed
        val serverUrl = runBlocking {
            serverSelector.getActiveUrlOrDefault()
                ?: serverSelector.resolveUrl()
        }
        val wasLocal = serverSelector.isLocalActive()
        try {
            return chain.proceed(buildRequest(originalRequest, serverUrl, wasLocal, cloudCredentials))
        } catch (e: IOException) {
            if (!shouldFailOver(originalRequest.method, e)) throw e
            // The request never reached the server: the network may have changed. Re-race once
            // and retry against the new winner; the retry is not retried again.
            serverSelector.reset()
            val newUrl = runBlocking { serverSelector.resolveUrl() }
            if (newUrl.trimEnd('/') == serverUrl.trimEnd('/')) throw e
            val nowLocal = serverSelector.isLocalActive()
            AppLog.d(TAG, "Failover: ${serverType(wasLocal)} -> ${serverType(nowLocal)} (${e.javaClass.simpleName})")
            return chain.proceed(buildRequest(originalRequest, newUrl, nowLocal, cloudCredentials))
        }
    }

    private fun serverType(local: Boolean) = if (local) "local" else "cloud"

    private fun buildRequest(
        originalRequest: Request,
        serverUrl: String,
        isLocal: Boolean,
        cloudCredentials: ServerCredentials
    ): Request {
        val base = serverUrl.trimEnd('/') + "/"
        // Replace placeholder host with active server URL
        val newUrl = originalRequest.url.toString()
            .replace("https://placeholder.openhab.org/", base)
        val requestBuilder = originalRequest.newBuilder()
            .url(newUrl)
        // Add auth header based on which server is active
        val authHeader = if (isLocal) {
            resolveLocalAuthHeader()
        } else {
            resolveCloudAuthHeader(cloudCredentials.username, cloudCredentials.password)
        }
        if (authHeader != null) {
            requestBuilder.header("Authorization", authHeader)
        }
        return requestBuilder.build()
    }

    private fun isPlaceholderRequest(url: HttpUrl): Boolean =
        url.scheme == PLACEHOLDER_SCHEME && url.host == PLACEHOLDER_HOST

    /**
     * Resolves the auth header for the local server.
     * Priority: API token (Bearer) > Basic Auth > no auth (null).
     */
    private fun resolveLocalAuthHeader(): String? {
        val localCreds = runBlocking { credentialStore.localCredentials.first() }
        return when {
            localCreds.hasApiToken -> "Bearer ${localCreds.apiToken}"
            localCreds.hasBasicAuth -> Credentials.basic(localCreds.username, localCreds.password)
            else -> null // No auth — common for LAN-only servers
        }
    }

    /**
     * Resolves the auth header for the cloud server (Basic Auth).
     */
    private fun resolveCloudAuthHeader(username: String, password: String): String? {
        return if (username.isNotBlank() && password.isNotBlank()) {
            Credentials.basic(username, password)
        } else {
            null
        }
    }
}
