package com.example.data.repository

import com.example.data.imap.ImapClient
import com.example.data.imap.ImapConnectionResult
import com.example.data.local.AccountConfig
import com.example.data.local.AccountPreferences
import com.example.data.local.CachedEmailEntity
import com.example.data.local.PlusAliasEntity
import com.example.data.local.PlusMailDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

enum class AliasStyle(val label: String) {
    RANDOM("Random"),
    READABLE("Readable"),
    DOT_PLUS("Dot+Plus"),
    TIMESTAMP("Timed"),
    CUSTOM("Custom")
}

data class SyncResult(
    val success: Boolean,
    val newMessagesCount: Int = 0,
    val errorMessage: String? = null
)

class PlusMailRepository(
    private val dao: PlusMailDao,
    private val preferences: AccountPreferences,
    private val imapClient: ImapClient = ImapClient()
) {

    val aliasesFlow: Flow<List<PlusAliasEntity>> = dao.observeAliases()
    val emailsFlow: Flow<List<CachedEmailEntity>> = dao.observeEmails()
    val accountConfigFlow: Flow<AccountConfig> = preferences.configFlow

    fun observeEmail(uid: Long): Flow<CachedEmailEntity?> = dao.observeEmailByUid(uid)

    suspend fun saveAccount(
        baseEmail: String,
        appPassword: String,
        imapHost: String,
        imapPort: Int,
        includeSpamFolder: Boolean,
        autoSyncSeconds: Int
    ) {
        preferences.saveAccount(
            baseEmail = baseEmail,
            appPassword = appPassword,
            imapHost = imapHost,
            imapPort = imapPort,
            includeSpamFolder = includeSpamFolder,
            autoSyncSeconds = autoSyncSeconds
        )
    }

    suspend fun updateBaseEmailOnly(baseEmail: String) {
        preferences.updateBaseEmailOnly(baseEmail)
    }

    suspend fun setOnlyShowPlusMails(onlyPlus: Boolean) {
        preferences.setOnlyShowPlusMails(onlyPlus)
    }

    suspend fun setIncludeSpamFolder(includeSpam: Boolean) {
        preferences.setIncludeSpamFolder(includeSpam)
    }

    suspend fun setAutoSyncSeconds(seconds: Int) {
        preferences.setAutoSyncSeconds(seconds)
    }

    suspend fun testConnection(
        baseEmail: String,
        appPassword: String,
        imapHost: String,
        imapPort: Int
    ): ImapConnectionResult = withContext(Dispatchers.IO) {
        imapClient.testConnection(imapHost, imapPort, baseEmail, appPassword)
    }

    suspend fun syncInbox(): SyncResult = withContext(Dispatchers.IO) {
        val config = preferences.configFlow.first()
        if (!config.isConfigured) {
            return@withContext SyncResult(
                success = false,
                errorMessage = "Configure your Gmail and 16-character App Password in Setup first."
            )
        }

        try {
            val existingUids = dao.getCachedUids().toSet()
            val fetched = imapClient.fetchRecentMessages(
                host = config.imapHost,
                port = config.imapPort,
                email = config.baseEmail,
                appPassword = config.appPassword,
                existingUids = existingUids,
                includeSpamFolder = config.includeSpamFolder,
                inboxLimit = 50,
                spamLimit = 20
            )

            if (fetched.isNotEmpty()) {
                val entities = fetched.map { msg ->
                    CachedEmailEntity(
                        uid = msg.uid,
                        messageId = msg.parsed.messageId,
                        fromAddress = msg.parsed.fromAddress,
                        fromName = msg.parsed.fromName,
                        toAddress = msg.parsed.toAddress,
                        deliveredTo = msg.parsed.deliveredTo,
                        subject = msg.parsed.subject,
                        dateHeader = msg.parsed.dateHeader,
                        receivedTimestamp = msg.parsed.receivedTimestamp,
                        snippet = msg.parsed.snippet,
                        textBody = msg.parsed.textBody,
                        detectedOtp = msg.parsed.detectedOtp,
                        verificationUrl = msg.parsed.verificationUrl,
                        isRead = msg.isRead
                    )
                }
                dao.upsertEmails(entities)
            }
            preferences.updateLastSync(System.currentTimeMillis())
            SyncResult(success = true, newMessagesCount = fetched.size)
        } catch (e: Exception) {
            SyncResult(
                success = false,
                errorMessage = e.message ?: "Failed to sync IMAP inbox"
            )
        }
    }

    suspend fun generateAlias(
        baseEmail: String,
        style: AliasStyle,
        customTag: String,
        note: String
    ): PlusAliasEntity? {
        val cleaned = baseEmail.trim().lowercase(Locale.ROOT)
        if (!cleaned.contains("@")) return null
        val rawLocal = cleaned.substringBefore("@").substringBefore("+")
        val domainPart = cleaned.substringAfter("@")
        if (rawLocal.isBlank() || domainPart.isBlank()) return null

        val localPart = if (style == AliasStyle.DOT_PLUS && isGmailDomain(domainPart)) {
            randomDotVariant(rawLocal)
        } else {
            rawLocal
        }

        val tag = when (style) {
            AliasStyle.RANDOM -> randomCode(6)
            AliasStyle.READABLE -> "${READABLE_WORDS.random()}${Random.nextInt(10, 99)}"
            AliasStyle.DOT_PLUS -> "${READABLE_WORDS.random()}${randomCode(3)}"
            AliasStyle.TIMESTAMP -> {
                val stamp = SimpleDateFormat("MMdd_HHmm", Locale.US).format(Date())
                "${stamp}_${randomCode(2)}"
            }
            AliasStyle.CUSTOM -> sanitizeTag(customTag).ifBlank { randomCode(6) }
        }

        val fullAddress = "$localPart+$tag@$domainPart"
        val entity = PlusAliasEntity(
            emailAddress = fullAddress,
            tag = tag,
            note = note.trim().ifBlank {
                if (style == AliasStyle.CUSTOM && customTag.isNotBlank()) customTag.trim() else ""
            }
        )
        dao.insertAlias(entity)
        return entity
    }

    suspend fun generateBatchAliases(
        baseEmail: String,
        style: AliasStyle = AliasStyle.RANDOM,
        count: Int = 5,
        prefixNote: String = ""
    ): List<PlusAliasEntity> {
        val cleaned = baseEmail.trim().lowercase(Locale.ROOT)
        if (!cleaned.contains("@")) return emptyList()
        val rawLocal = cleaned.substringBefore("@").substringBefore("+")
        val domainPart = cleaned.substringAfter("@")
        if (rawLocal.isBlank() || domainPart.isBlank()) return emptyList()

        val list = (1..count).map { idx ->
            val local = if (style == AliasStyle.DOT_PLUS && isGmailDomain(domainPart)) {
                randomDotVariant(rawLocal)
            } else {
                rawLocal
            }
            val tag = when (style) {
                AliasStyle.READABLE -> "${READABLE_WORDS.random()}${Random.nextInt(10, 99)}$idx"
                AliasStyle.DOT_PLUS -> "${READABLE_WORDS.random()}${randomCode(3)}"
                else -> "${randomCode(5)}$idx"
            }
            PlusAliasEntity(
                emailAddress = "$local+$tag@$domainPart",
                tag = tag,
                note = prefixNote.trim()
            )
        }
        dao.insertAliases(list)
        return list
    }

    suspend fun toggleAliasPinned(id: Long, currentlyPinned: Boolean) {
        dao.updateAliasPinned(id, !currentlyPinned)
    }

    suspend fun updateAliasNote(id: Long, note: String) {
        dao.updateAliasNote(id, note.trim())
    }

    suspend fun deleteAlias(id: Long) {
        dao.deleteAliasById(id)
    }

    suspend fun markEmailRead(uid: Long) {
        dao.markEmailRead(uid)
    }

    suspend fun markAllEmailsRead() {
        dao.markAllRead()
    }

    suspend fun deleteEmailByUid(uid: Long) {
        dao.deleteEmailByUid(uid)
    }

    suspend fun clearCachedEmails() {
        dao.clearCachedEmails()
    }

    private fun sanitizeTag(raw: String): String {
        return raw.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9._\-]"""), "")
            .take(28)
    }

    private fun randomCode(length: Int): String {
        val chars = "abcdefghjkmnpqrstuvwxyz23456789"
        return buildString {
            repeat(length) {
                append(chars[Random.nextInt(chars.length)])
            }
        }
    }

    companion object {
        private val READABLE_WORDS = listOf(
            "swift", "mint", "pulse", "spark", "nova",
            "echo", "jade", "bolt", "lynx", "orbit",
            "aero", "flux", "kite", "peak", "halo"
        )

        fun isGmailDomain(domain: String): Boolean {
            val d = domain.lowercase(Locale.ROOT)
            return d == "gmail.com" || d == "googlemail.com"
        }

        fun randomDotVariant(rawLocal: String): String {
            val stripped = rawLocal.replace(".", "")
            if (stripped.length <= 2) return stripped
            val sb = StringBuilder()
            var dotsInserted = 0
            for (i in stripped.indices) {
                sb.append(stripped[i])
                if (i < stripped.length - 1 && dotsInserted < 3 && Random.nextBoolean()) {
                    sb.append('.')
                    dotsInserted++
                }
            }
            if (dotsInserted == 0) {
                sb.insert(1, '.')
            }
            return sb.toString()
        }

        fun isPlusMailAddress(email: String): Boolean {
            val local = email.substringBefore("@")
            return local.contains("+")
        }

        fun isFromSpamFolder(uid: Long): Boolean = uid < 0L

        fun matchesAlias(email: CachedEmailEntity, aliasEmail: String): Boolean {
            val target = normalizeGmailLike(aliasEmail)
            return normalizeGmailLike(email.deliveredTo) == target ||
                normalizeGmailLike(email.toAddress) == target
        }

        fun normalizeGmailLike(email: String): String {
            val clean = email.trim().lowercase(Locale.ROOT)
            if (!clean.contains("@")) return clean
            val local = clean.substringBefore("@")
            val domain = clean.substringAfter("@")
            return if (domain == "gmail.com" || domain == "googlemail.com") {
                val base = local.substringBefore("+").replace(".", "")
                val tag = if (local.contains("+")) "+${local.substringAfter("+")}" else ""
                "$base$tag@gmail.com"
            } else {
                clean
            }
        }
    }
}
