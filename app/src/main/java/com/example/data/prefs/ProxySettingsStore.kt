package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.VideoProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.clipForgeDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "clipforge_settings"
)

data class ProxySettings(
    val proxyBaseUrl: String = "",
    val notificationsEnabled: Boolean = true,
    val guestCredits: Int = 50,
    val guestTotalGenerated: Int = 0,
    val guestPreferredProvider: String = VideoProvider.GEMINI_OMNI.name
)

class ProxySettingsStore(private val context: Context) {
    private val keyProxyBaseUrl = stringPreferencesKey("proxy_base_url")
    private val keyNotificationsEnabled = booleanPreferencesKey("notifications_enabled")
    private val keyGuestCredits = intPreferencesKey("guest_credits")
    private val keyGuestTotalGenerated = intPreferencesKey("guest_total_generated")
    private val keyGuestProvider = stringPreferencesKey("guest_preferred_provider")

    val settingsFlow: Flow<ProxySettings> = context.clipForgeDataStore.data.map { prefs ->
        ProxySettings(
            proxyBaseUrl = prefs[keyProxyBaseUrl].orEmpty(),
            notificationsEnabled = prefs[keyNotificationsEnabled] ?: true,
            guestCredits = prefs[keyGuestCredits] ?: 50,
            guestTotalGenerated = prefs[keyGuestTotalGenerated] ?: 0,
            guestPreferredProvider = prefs[keyGuestProvider] ?: VideoProvider.GEMINI_OMNI.name
        )
    }

    suspend fun getSettings(): ProxySettings = settingsFlow.first()

    suspend fun updateProxyBaseUrl(url: String) {
        val normalized = url.trim().trimEnd('/')
        context.clipForgeDataStore.edit { prefs ->
            prefs[keyProxyBaseUrl] = normalized
        }
    }

    suspend fun updateNotificationsEnabled(enabled: Boolean) {
        context.clipForgeDataStore.edit { prefs ->
            prefs[keyNotificationsEnabled] = enabled
        }
    }

    suspend fun spendGuestCredits(cost: Int) {
        context.clipForgeDataStore.edit { prefs ->
            val current = prefs[keyGuestCredits] ?: 50
            val total = prefs[keyGuestTotalGenerated] ?: 0
            prefs[keyGuestCredits] = (current - cost).coerceAtLeast(0)
            prefs[keyGuestTotalGenerated] = total + 1
        }
    }

    suspend fun addGuestCredits(amount: Int) {
        context.clipForgeDataStore.edit { prefs ->
            val current = prefs[keyGuestCredits] ?: 50
            prefs[keyGuestCredits] = (current + amount).coerceAtMost(100000)
        }
    }

    suspend fun updateGuestProvider(provider: VideoProvider) {
        context.clipForgeDataStore.edit { prefs ->
            prefs[keyGuestProvider] = provider.name
        }
    }
}
