package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.imap.ImapConnectionResult
import com.example.data.local.AccountConfig
import com.example.data.local.AccountPreferences
import com.example.data.local.AppDatabase
import com.example.data.local.CachedEmailEntity
import com.example.data.local.PlusAliasEntity
import com.example.data.repository.AliasStyle
import com.example.data.repository.PlusMailRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AliasWithCount(
    val alias: PlusAliasEntity,
    val messageCount: Int,
    val unreadCount: Int
)

data class GeneratorUiState(
    val baseEmailInput: String = "",
    val selectedStyle: AliasStyle = AliasStyle.RANDOM,
    val customTagInput: String = "",
    val noteInput: String = "",
    val searchQuery: String = "",
    val latestGeneratedEmail: String? = null,
    val aliases: List<AliasWithCount> = emptyList(),
    val isAccountConfigured: Boolean = false
)

data class InboxUiState(
    val emails: List<CachedEmailEntity> = emptyList(),
    val activeAliasFilter: String? = null,
    val onlyPlusMails: Boolean = true,
    val isSyncing: Boolean = false,
    val lastSyncTimestamp: Long = 0L,
    val isAccountConfigured: Boolean = false
)

data class SettingsUiState(
    val baseEmail: String = "",
    val appPassword: String = "",
    val imapHost: String = "imap.gmail.com",
    val imapPort: String = "993",
    val isTestingConnection: Boolean = false,
    val connectionResult: ImapConnectionResult? = null
)

class PlusMailViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val preferences = AccountPreferences(application)
    private val repository = PlusMailRepository(database.plusMailDao(), preferences)

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private val generatorDraft = MutableStateFlow(GeneratorDraft())
    private val inboxControls = MutableStateFlow(InboxControls())
    private val settingsDraft = MutableStateFlow<SettingsDraft?>(null)
    private val connectionTestState = MutableStateFlow<ConnectionTestState>(ConnectionTestState())

    val accountConfig: StateFlow<AccountConfig> = repository.accountConfigFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AccountConfig())

    val generatorUiState: StateFlow<GeneratorUiState> = combine(
        repository.aliasesFlow,
        repository.emailsFlow,
        repository.accountConfigFlow,
        generatorDraft
    ) { aliases, emails, config, draft ->
        val effectiveBase = draft.baseEmailOverride ?: config.baseEmail
        val enriched = aliases.map { alias ->
            val matched = emails.filter { PlusMailRepository.matchesAlias(it, alias.emailAddress) }
            AliasWithCount(
                alias = alias,
                messageCount = matched.size,
                unreadCount = matched.count { !it.isRead }
            )
        }
        val query = draft.searchQuery.trim()
        val filtered = if (query.isBlank()) {
            enriched
        } else {
            enriched.filter {
                it.alias.emailAddress.contains(query, ignoreCase = true) ||
                    it.alias.note.contains(query, ignoreCase = true) ||
                    it.alias.tag.contains(query, ignoreCase = true)
            }
        }
        GeneratorUiState(
            baseEmailInput = effectiveBase,
            selectedStyle = draft.selectedStyle,
            customTagInput = draft.customTagInput,
            noteInput = draft.noteInput,
            searchQuery = draft.searchQuery,
            latestGeneratedEmail = draft.latestGeneratedEmail,
            aliases = filtered,
            isAccountConfigured = config.isConfigured
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GeneratorUiState())

    val inboxUiState: StateFlow<InboxUiState> = combine(
        repository.emailsFlow,
        repository.accountConfigFlow,
        inboxControls
    ) { emails, config, controls ->
        val filtered = when {
            controls.aliasFilter != null -> emails.filter {
                PlusMailRepository.matchesAlias(it, controls.aliasFilter)
            }
            config.onlyShowPlusMails -> emails.filter {
                PlusMailRepository.isPlusMailAddress(it.deliveredTo) ||
                    PlusMailRepository.isPlusMailAddress(it.toAddress)
            }
            else -> emails
        }
        InboxUiState(
            emails = filtered,
            activeAliasFilter = controls.aliasFilter,
            onlyPlusMails = config.onlyShowPlusMails,
            isSyncing = controls.isSyncing,
            lastSyncTimestamp = config.lastSyncTimestamp,
            isAccountConfigured = config.isConfigured
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), InboxUiState())

    val settingsUiState: StateFlow<SettingsUiState> = combine(
        repository.accountConfigFlow,
        settingsDraft,
        connectionTestState
    ) { config, draft, test ->
        val current = draft ?: SettingsDraft(
            baseEmail = config.baseEmail,
            appPassword = config.appPassword,
            imapHost = config.imapHost,
            imapPort = config.imapPort.toString()
        )
        SettingsUiState(
            baseEmail = current.baseEmail,
            appPassword = current.appPassword,
            imapHost = current.imapHost,
            imapPort = current.imapPort,
            isTestingConnection = test.isTesting,
            connectionResult = test.result
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    fun observeEmail(uid: Long): Flow<CachedEmailEntity?> = repository.observeEmail(uid)

    fun onBaseEmailInputChanged(value: String) {
        generatorDraft.update { it.copy(baseEmailOverride = value) }
    }

    fun onStyleSelected(style: AliasStyle) {
        generatorDraft.update { it.copy(selectedStyle = style) }
    }

    fun onCustomTagChanged(value: String) {
        generatorDraft.update { it.copy(customTagInput = value) }
    }

    fun onNoteChanged(value: String) {
        generatorDraft.update { it.copy(noteInput = value) }
    }

    fun onSearchQueryChanged(value: String) {
        generatorDraft.update { it.copy(searchQuery = value) }
    }

    fun generatePlusAlias(onGenerated: (String) -> Unit = {}) {
        val state = generatorUiState.value
        val base = state.baseEmailInput.trim()
        if (!base.contains("@") || base.substringBefore("@").isBlank() || base.substringAfter("@").isBlank()) {
            _snackbarMessages.tryEmit("Enter a valid base email address first (e.g. you@gmail.com)")
            return
        }
        viewModelScope.launch {
            if (accountConfig.value.baseEmail.isBlank()) {
                repository.updateBaseEmailOnly(base)
            }
            val created = repository.generateAlias(
                baseEmail = base,
                style = state.selectedStyle,
                customTag = state.customTagInput,
                note = state.noteInput
            )
            if (created != null) {
                generatorDraft.update {
                    it.copy(
                        latestGeneratedEmail = created.emailAddress,
                        customTagInput = if (state.selectedStyle == AliasStyle.CUSTOM) "" else it.customTagInput,
                        noteInput = ""
                    )
                }
                onGenerated(created.emailAddress)
            }
        }
    }

    fun generateBatchFive(onBatchCreated: (List<String>) -> Unit = {}) {
        val base = generatorUiState.value.baseEmailInput.trim()
        if (!base.contains("@")) {
            _snackbarMessages.tryEmit("Enter a valid base email address first")
            return
        }
        val note = generatorDraft.value.noteInput
        viewModelScope.launch {
            if (accountConfig.value.baseEmail.isBlank()) {
                repository.updateBaseEmailOnly(base)
            }
            val created = repository.generateBatchAliases(baseEmail = base, count = 5, prefixNote = note)
            if (created.isNotEmpty()) {
                generatorDraft.update {
                    it.copy(
                        latestGeneratedEmail = created.first().emailAddress,
                        noteInput = ""
                    )
                }
                onBatchCreated(created.map { it.emailAddress })
                _snackbarMessages.tryEmit("Created 5 Plus Mail aliases and copied list")
            }
        }
    }

    fun toggleAliasPinned(id: Long, currentlyPinned: Boolean) {
        viewModelScope.launch {
            repository.toggleAliasPinned(id, currentlyPinned)
        }
    }

    fun deleteAlias(id: Long) {
        viewModelScope.launch {
            repository.deleteAlias(id)
            _snackbarMessages.tryEmit("Alias removed")
        }
    }

    fun setAliasFilter(aliasEmail: String?) {
        inboxControls.update { it.copy(aliasFilter = aliasEmail) }
    }

    fun setOnlyShowPlusMails(onlyPlus: Boolean) {
        viewModelScope.launch {
            repository.setOnlyShowPlusMails(onlyPlus)
        }
    }

    fun syncInbox() {
        if (inboxControls.value.isSyncing) return
        viewModelScope.launch {
            inboxControls.update { it.copy(isSyncing = true) }
            val result = repository.syncInbox()
            inboxControls.update { it.copy(isSyncing = false) }
            if (result.success) {
                val msg = if (result.newMessagesCount > 0) {
                    "Synced ${result.newMessagesCount} new message(s)"
                } else {
                    "Inbox is up to date"
                }
                _snackbarMessages.tryEmit(msg)
            } else {
                _snackbarMessages.tryEmit(result.errorMessage ?: "Sync failed")
            }
        }
    }

    fun markEmailRead(uid: Long) {
        viewModelScope.launch {
            repository.markEmailRead(uid)
        }
    }

    fun onSettingsFieldChanged(
        baseEmail: String? = null,
        appPassword: String? = null,
        imapHost: String? = null,
        imapPort: String? = null
    ) {
        val current = settingsUiState.value
        settingsDraft.value = SettingsDraft(
            baseEmail = baseEmail ?: current.baseEmail,
            appPassword = appPassword ?: current.appPassword,
            imapHost = imapHost ?: current.imapHost,
            imapPort = imapPort ?: current.imapPort
        )
        connectionTestState.update { it.copy(result = null) }
    }

    fun saveAccountSettings() {
        val current = settingsUiState.value
        val portInt = current.imapPort.toIntOrNull() ?: 993
        viewModelScope.launch {
            repository.saveAccount(
                baseEmail = current.baseEmail,
                appPassword = current.appPassword,
                imapHost = current.imapHost,
                imapPort = portInt
            )
            generatorDraft.update { it.copy(baseEmailOverride = null) }
            _snackbarMessages.tryEmit("Account saved on device")
        }
    }

    fun testImapConnection() {
        val current = settingsUiState.value
        val portInt = current.imapPort.toIntOrNull() ?: 993
        viewModelScope.launch {
            connectionTestState.value = ConnectionTestState(isTesting = true, result = null)
            val result = repository.testConnection(
                baseEmail = current.baseEmail,
                appPassword = current.appPassword,
                imapHost = current.imapHost,
                imapPort = portInt
            )
            connectionTestState.value = ConnectionTestState(isTesting = false, result = result)
            if (result.success) {
                repository.saveAccount(
                    baseEmail = current.baseEmail,
                    appPassword = current.appPassword,
                    imapHost = current.imapHost,
                    imapPort = portInt
                )
            }
        }
    }

    fun clearCachedEmails() {
        viewModelScope.launch {
            repository.clearCachedEmails()
            _snackbarMessages.tryEmit("Local email cache cleared")
        }
    }

    fun notifyCopied(label: String) {
        _snackbarMessages.tryEmit("Copied $label")
    }

    private data class GeneratorDraft(
        val baseEmailOverride: String? = null,
        val selectedStyle: AliasStyle = AliasStyle.RANDOM,
        val customTagInput: String = "",
        val noteInput: String = "",
        val searchQuery: String = "",
        val latestGeneratedEmail: String? = null
    )

    private data class InboxControls(
        val aliasFilter: String? = null,
        val isSyncing: Boolean = false
    )

    private data class SettingsDraft(
        val baseEmail: String,
        val appPassword: String,
        val imapHost: String,
        val imapPort: String
    )

    private data class ConnectionTestState(
        val isTesting: Boolean = false,
        val result: ImapConnectionResult? = null
    )
}
