package com.pricesniper.app.data.prefs

import android.content.Context
import android.content.SharedPreferences
import android.webkit.CookieManager
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.pricesniper.app.data.model.Store
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SniperSettings(
    val maxDailySpendCap: Double = 5000.0,
    val cancelCountdownSeconds: Int = 10,
    val pollingIntervalMinutes: Int = 30,
    val wifiOnly: Boolean = false,
    val confirmedStores: Set<String> = emptySet(),
    val hasGeminiApiKey: Boolean = false,
    val geminiModel: String = GEMINI_MODEL_DEFAULT
) {
    companion object {
        const val GEMINI_MODEL_DEFAULT = "gemini-3.5-flash-lite"
        const val GEMINI_MODEL_SECONDARY = "gemini-3.8-flash"
        val SUPPORTED_GEMINI_MODELS = listOf(GEMINI_MODEL_DEFAULT, GEMINI_MODEL_SECONDARY)
    }
}

data class StoreSessionStatus(
    val store: Store,
    val isLoggedIn: Boolean,
    val detail: String
)

class AppSettings(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val securePrefs: SharedPreferences by lazy { createEncryptedPrefs(appContext) }

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<SniperSettings> = _settings.asStateFlow()

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        return runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                SECURE_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse {
            context.getSharedPreferences(SECURE_PREFS_FALLBACK, Context.MODE_PRIVATE)
        }
    }

    private fun load(): SniperSettings {
        val cap = prefs.getFloat(KEY_DAILY_CAP, 5000f).toDouble().coerceAtLeast(0.0)
        val countdown = prefs.getInt(KEY_COUNTDOWN_SECONDS, 10).coerceIn(5, 60)
        val interval = prefs.getInt(KEY_POLL_INTERVAL, 30).let {
            if (it in listOf(15, 30, 60)) it else 30
        }
        val wifiOnly = prefs.getBoolean(KEY_WIFI_ONLY, false)
        val confirmed = prefs.getStringSet(KEY_CONFIRMED_STORES, emptySet())?.toSet() ?: emptySet()
        val savedModel = prefs.getString(KEY_GEMINI_MODEL, SniperSettings.GEMINI_MODEL_DEFAULT)
            ?.takeIf { it in SniperSettings.SUPPORTED_GEMINI_MODELS }
            ?: SniperSettings.GEMINI_MODEL_DEFAULT
        val hasKey = getGeminiApiKey().isNotBlank()

        return SniperSettings(
            maxDailySpendCap = cap,
            cancelCountdownSeconds = countdown,
            pollingIntervalMinutes = interval,
            wifiOnly = wifiOnly,
            confirmedStores = confirmed,
            hasGeminiApiKey = hasKey,
            geminiModel = savedModel
        )
    }

    fun getGeminiApiKey(): String {
        return runCatching { securePrefs.getString(KEY_GEMINI_API_KEY, "").orEmpty().trim() }
            .getOrDefault("")
    }

    fun saveGeminiApiKey(apiKey: String) {
        val clean = apiKey.trim()
        runCatching {
            securePrefs.edit().putString(KEY_GEMINI_API_KEY, clean).apply()
        }
        _settings.value = _settings.value.copy(hasGeminiApiKey = clean.isNotBlank())
    }

    fun clearGeminiApiKey() {
        runCatching {
            securePrefs.edit().remove(KEY_GEMINI_API_KEY).apply()
        }
        _settings.value = _settings.value.copy(hasGeminiApiKey = false)
    }

    fun updateGeminiModel(model: String) {
        val sanitized = if (model in SniperSettings.SUPPORTED_GEMINI_MODELS) {
            model
        } else {
            SniperSettings.GEMINI_MODEL_DEFAULT
        }
        prefs.edit().putString(KEY_GEMINI_MODEL, sanitized).apply()
        _settings.value = _settings.value.copy(geminiModel = sanitized)
    }

    fun updateMaxDailySpendCap(cap: Double) {
        val sanitized = cap.coerceIn(0.0, 500000.0)
        prefs.edit().putFloat(KEY_DAILY_CAP, sanitized.toFloat()).apply()
        _settings.value = _settings.value.copy(maxDailySpendCap = sanitized)
    }

    fun updateCancelCountdownSeconds(seconds: Int) {
        val sanitized = seconds.coerceIn(5, 60)
        prefs.edit().putInt(KEY_COUNTDOWN_SECONDS, sanitized).apply()
        _settings.value = _settings.value.copy(cancelCountdownSeconds = sanitized)
    }

    fun updatePollingIntervalMinutes(minutes: Int) {
        val sanitized = if (minutes in listOf(15, 30, 60)) minutes else 30
        prefs.edit().putInt(KEY_POLL_INTERVAL, sanitized).apply()
        _settings.value = _settings.value.copy(pollingIntervalMinutes = sanitized)
    }

    fun updateWifiOnly(wifiOnly: Boolean) {
        prefs.edit().putBoolean(KEY_WIFI_ONLY, wifiOnly).apply()
        _settings.value = _settings.value.copy(wifiOnly = wifiOnly)
    }

    fun setStoreSessionConfirmed(store: Store, confirmed: Boolean) {
        val updated = _settings.value.confirmedStores.toMutableSet().apply {
            if (confirmed) add(store.id) else remove(store.id)
        }
        prefs.edit().putStringSet(KEY_CONFIRMED_STORES, updated).apply()
        _settings.value = _settings.value.copy(confirmedStores = updated)
    }

    fun inspectStoreSession(store: Store): StoreSessionStatus {
        val cookieManager = runCatching { CookieManager.getInstance() }.getOrNull()
        val rawCookies = cookieManager?.getCookie(store.baseUrl).orEmpty()
        val cookieKeys = rawCookies.split(";")
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx > 0) part.substring(0, idx).trim() else null
            }
            .filter { it.isNotEmpty() }

        val matchedAuthKeys = cookieKeys.filter { key ->
            store.authCookieHints.any { hint ->
                key.equals(hint, ignoreCase = true) ||
                    (hint.length >= 4 && key.contains(hint, ignoreCase = true))
            }
        }

        val userConfirmed = _settings.value.confirmedStores.contains(store.id)
        return when {
            matchedAuthKeys.isNotEmpty() -> StoreSessionStatus(
                store = store,
                isLoggedIn = true,
                detail = "Active session (${matchedAuthKeys.size} auth cookie${if (matchedAuthKeys.size == 1) "" else "s"})"
            )
            userConfirmed && cookieKeys.isNotEmpty() -> StoreSessionStatus(
                store = store,
                isLoggedIn = true,
                detail = "Session verified (${cookieKeys.size} cookies saved)"
            )
            cookieKeys.isNotEmpty() -> StoreSessionStatus(
                store = store,
                isLoggedIn = false,
                detail = "Cookies present, sign-in not detected"
            )
            else -> StoreSessionStatus(
                store = store,
                isLoggedIn = false,
                detail = "Not signed in"
            )
        }
    }

    fun clearStoreCookies(store: Store) {
        val cookieManager = runCatching { CookieManager.getInstance() }.getOrNull()
        if (cookieManager != null) {
            val urls = listOf(store.baseUrl, "https://${store.domain}", "https://m.${store.domain}")
            for (url in urls) {
                val cookies = cookieManager.getCookie(url).orEmpty()
                cookies.split(";").forEach { part ->
                    val name = part.substringBefore("=").trim()
                    if (name.isNotEmpty()) {
                        cookieManager.setCookie(url, "$name=; Max-Age=0; path=/; domain=.${store.domain}")
                        cookieManager.setCookie(url, "$name=; Max-Age=0; path=/")
                    }
                }
            }
            cookieManager.flush()
        }
        setStoreSessionConfirmed(store, false)
    }

    fun isCancelRequested(productId: Long): Boolean {
        val ts = prefs.getLong("${KEY_CANCEL_PREFIX}$productId", 0L)
        return System.currentTimeMillis() - ts < 120_000L
    }

    fun markCancelRequested(productId: Long) {
        prefs.edit().putLong("${KEY_CANCEL_PREFIX}$productId", System.currentTimeMillis()).apply()
    }

    fun clearCancelRequested(productId: Long) {
        prefs.edit().remove("${KEY_CANCEL_PREFIX}$productId").apply()
    }

    companion object {
        private const val PREFS_NAME = "price_sniper_prefs"
        private const val SECURE_PREFS_NAME = "price_sniper_secure_prefs"
        private const val SECURE_PREFS_FALLBACK = "price_sniper_secure_fallback"
        private const val KEY_DAILY_CAP = "max_daily_spend_cap"
        private const val KEY_COUNTDOWN_SECONDS = "cancel_countdown_seconds"
        private const val KEY_POLL_INTERVAL = "polling_interval_minutes"
        private const val KEY_WIFI_ONLY = "wifi_only"
        private const val KEY_CONFIRMED_STORES = "confirmed_stores"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_CANCEL_PREFIX = "cancel_order_"
    }
}
