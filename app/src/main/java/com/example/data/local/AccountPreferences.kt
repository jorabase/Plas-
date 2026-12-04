package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.accountDataStore: DataStore<Preferences> by preferencesDataStore(name = "plusmail_prefs")

data class AccountConfig(
    val baseEmail: String = "",
    val appPassword: String = "",
    val imapHost: String = "imap.gmail.com",
    val imapPort: Int = 993,
    val onlyShowPlusMails: Boolean = true,
    val includeSpamFolder: Boolean = true,
    val autoSyncSeconds: Int = 15,
    val lastSyncTimestamp: Long = 0L
) {
    val isConfigured: Boolean
        get() = baseEmail.contains("@") && appPassword.replace(" ", "").isNotBlank()
}

class AccountPreferences(private val context: Context) {

    private object Keys {
        val BASE_EMAIL = stringPreferencesKey("base_email")
        val APP_PASSWORD = stringPreferencesKey("app_password")
        val IMAP_HOST = stringPreferencesKey("imap_host")
        val IMAP_PORT = intPreferencesKey("imap_port")
        val ONLY_PLUS_MAILS = booleanPreferencesKey("only_plus_mails")
        val INCLUDE_SPAM = booleanPreferencesKey("include_spam_folder")
        val AUTO_SYNC_SECONDS = intPreferencesKey("auto_sync_seconds")
        val LAST_SYNC = longPreferencesKey("last_sync_timestamp")
    }

    val configFlow: Flow<AccountConfig> = context.accountDataStore.data.map { prefs ->
        AccountConfig(
            baseEmail = prefs[Keys.BASE_EMAIL] ?: "",
            appPassword = prefs[Keys.APP_PASSWORD] ?: "",
            imapHost = prefs[Keys.IMAP_HOST]?.ifBlank { "imap.gmail.com" } ?: "imap.gmail.com",
            imapPort = prefs[Keys.IMAP_PORT] ?: 993,
            onlyShowPlusMails = prefs[Keys.ONLY_PLUS_MAILS] ?: true,
            includeSpamFolder = prefs[Keys.INCLUDE_SPAM] ?: true,
            autoSyncSeconds = prefs[Keys.AUTO_SYNC_SECONDS] ?: 15,
            lastSyncTimestamp = prefs[Keys.LAST_SYNC] ?: 0L
        )
    }

    suspend fun saveAccount(
        baseEmail: String,
        appPassword: String,
        imapHost: String,
        imapPort: Int,
        includeSpamFolder: Boolean,
        autoSyncSeconds: Int
    ) {
        context.accountDataStore.edit { prefs ->
            prefs[Keys.BASE_EMAIL] = baseEmail.trim()
            prefs[Keys.APP_PASSWORD] = appPassword.trim()
            prefs[Keys.IMAP_HOST] = imapHost.trim().ifBlank { "imap.gmail.com" }
            prefs[Keys.IMAP_PORT] = imapPort.coerceIn(1, 65535)
            prefs[Keys.INCLUDE_SPAM] = includeSpamFolder
            prefs[Keys.AUTO_SYNC_SECONDS] = autoSyncSeconds
        }
    }

    suspend fun updateBaseEmailOnly(baseEmail: String) {
        context.accountDataStore.edit { prefs ->
            prefs[Keys.BASE_EMAIL] = baseEmail.trim()
        }
    }

    suspend fun setOnlyShowPlusMails(onlyPlus: Boolean) {
        context.accountDataStore.edit { prefs ->
            prefs[Keys.ONLY_PLUS_MAILS] = onlyPlus
        }
    }

    suspend fun setIncludeSpamFolder(includeSpam: Boolean) {
        context.accountDataStore.edit { prefs ->
            prefs[Keys.INCLUDE_SPAM] = includeSpam
        }
    }

    suspend fun setAutoSyncSeconds(seconds: Int) {
        context.accountDataStore.edit { prefs ->
            prefs[Keys.AUTO_SYNC_SECONDS] = seconds
        }
    }

    suspend fun updateLastSync(timestamp: Long) {
        context.accountDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC] = timestamp
        }
    }
}
