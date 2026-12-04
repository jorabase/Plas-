package com.example.data.imap

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.Locale
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class ImapConnectionResult(
    val success: Boolean,
    val message: String,
    val inboxTotal: Int = 0
)

data class FetchedImapMessage(
    val uid: Long,
    val isRead: Boolean,
    val isFromSpam: Boolean,
    val parsed: ParsedEmail
)

class ImapClient {

    private var tagCounter = 0

    private fun nextTag(): String {
        tagCounter += 1
        return "A%04d".format(Locale.US, tagCounter)
    }

    fun testConnection(
        host: String,
        port: Int,
        email: String,
        appPassword: String
    ): ImapConnectionResult {
        return try {
            withAuthenticatedSession(host, port, email, appPassword) { reader, writer ->
                val exists = examineMailbox(reader, writer, "INBOX")
                    ?: throw IllegalStateException("Could not open INBOX")
                ImapConnectionResult(
                    success = true,
                    message = "Connected to $host ($exists messages in INBOX)",
                    inboxTotal = exists
                )
            }
        } catch (e: Exception) {
            ImapConnectionResult(
                success = false,
                message = friendlyImapError(e)
            )
        }
    }

    fun fetchRecentMessages(
        host: String,
        port: Int,
        email: String,
        appPassword: String,
        existingUids: Set<Long>,
        includeSpamFolder: Boolean = true,
        inboxLimit: Int = 50,
        spamLimit: Int = 20
    ): List<FetchedImapMessage> {
        return try {
            withAuthenticatedSession(host, port, email, appPassword) { reader, writer ->
                val allFetched = ArrayList<FetchedImapMessage>()

                val inboxExists = examineMailbox(reader, writer, "INBOX")
                    ?: throw IllegalStateException("Could not open INBOX")
                if (inboxExists > 0) {
                    allFetched += fetchFromCurrentMailbox(
                        reader = reader,
                        writer = writer,
                        exists = inboxExists,
                        existingUids = existingUids,
                        limit = inboxLimit,
                        isSpam = false
                    )
                }

                if (includeSpamFolder) {
                    val spamExists = examineMailbox(reader, writer, "[Gmail]/Spam")
                    if (spamExists != null && spamExists > 0) {
                        allFetched += fetchFromCurrentMailbox(
                            reader = reader,
                            writer = writer,
                            exists = spamExists,
                            existingUids = existingUids,
                            limit = spamLimit,
                            isSpam = true
                        )
                    }
                }

                allFetched
            }
        } catch (e: Exception) {
            throw IllegalStateException(friendlyImapError(e), e)
        }
    }

    private fun examineMailbox(
        reader: ImapStreamReader,
        writer: OutputStream,
        mailbox: String
    ): Int? {
        val tag = nextTag()
        sendCommand(writer, "$tag EXAMINE ${quoteImapString(mailbox)}")
        val responses = readUntilTagged(reader, tag)
        val result = responses.lastOrNull()?.line ?: ""
        if (!result.startsWith("$tag OK", ignoreCase = true)) {
            return null
        }
        return responses.firstNotNullOfOrNull { resp ->
            Regex("""^\*\s+(\d+)\s+EXISTS""", RegexOption.IGNORE_CASE)
                .find(resp.line)?.groupValues?.getOrNull(1)?.toIntOrNull()
        } ?: 0
    }

    private fun fetchFromCurrentMailbox(
        reader: ImapStreamReader,
        writer: OutputStream,
        exists: Int,
        existingUids: Set<Long>,
        limit: Int,
        isSpam: Boolean
    ): List<FetchedImapMessage> {
        val startSeq = maxOf(1, exists - limit + 1)
        val metaTag = nextTag()
        sendCommand(writer, "$metaTag FETCH $startSeq:$exists (UID FLAGS RFC822.SIZE)")
        val metaResponses = readUntilTagged(reader, metaTag)

        data class MessageMeta(
            val rawUid: Long,
            val storedUid: Long,
            val isRead: Boolean,
            val sizeBytes: Int
        )

        val metas = metaResponses.mapNotNull { resp ->
            if (!resp.line.startsWith("* ") || !resp.line.contains("FETCH")) return@mapNotNull null
            val rawUid = Regex("""UID\s+(\d+)""", RegexOption.IGNORE_CASE)
                .find(resp.line)?.groupValues?.getOrNull(1)?.toLongOrNull()
                ?: return@mapNotNull null
            val storedUid = if (isSpam) -rawUid else rawUid
            val isRead = resp.line.contains("\\Seen", ignoreCase = true)
            val size = Regex("""RFC822\.SIZE\s+(\d+)""", RegexOption.IGNORE_CASE)
                .find(resp.line)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            MessageMeta(rawUid, storedUid, isRead, size)
        }

        val toDownload = metas.filter { it.storedUid !in existingUids }
        val results = ArrayList<FetchedImapMessage>(toDownload.size)

        for (meta in toDownload.sortedByDescending { it.rawUid }) {
            val fetchTag = nextTag()
            val fetchItem = if (meta.sizeBytes > 512_000) {
                "BODY.PEEK[]<0.65536>"
            } else {
                "BODY.PEEK[]"
            }
            sendCommand(writer, "$fetchTag UID FETCH ${meta.rawUid} ($fetchItem)")
            val bodyResponses = readUntilTagged(reader, fetchTag)
            val rawPayload = bodyResponses.firstNotNullOfOrNull { it.literals.firstOrNull() }
            if (rawPayload != null && rawPayload.isNotEmpty()) {
                val parsed = MimeParser.parseRawEmail(rawPayload)
                results.add(
                    FetchedImapMessage(
                        uid = meta.storedUid,
                        isRead = meta.isRead,
                        isFromSpam = isSpam,
                        parsed = parsed
                    )
                )
            }
        }
        return results
    }

    private fun <T> withAuthenticatedSession(
        host: String,
        port: Int,
        email: String,
        appPassword: String,
        block: (ImapStreamReader, OutputStream) -> T
    ): T {
        val cleanHost = host.trim().ifBlank { "imap.gmail.com" }
        val cleanEmail = email.trim()
        val cleanPassword = appPassword.replace(" ", "").trim()

        if (cleanEmail.isBlank() || cleanPassword.isBlank()) {
            throw IllegalArgumentException("Please configure both your email and App Password in Setup.")
        }

        val socket = SSLSocketFactory.getDefault().createSocket() as SSLSocket
        try {
            socket.soTimeout = 20_000
            socket.connect(InetSocketAddress(cleanHost, port), 12_000)
            socket.startHandshake()

            val reader = ImapStreamReader(BufferedInputStream(socket.getInputStream()))
            val writer = socket.getOutputStream()

            val greeting = reader.readResponse()
            if (!greeting.line.startsWith("* OK", ignoreCase = true)) {
                throw IllegalStateException("Unexpected IMAP greeting: ${greeting.line}")
            }

            val loginTag = nextTag()
            sendCommand(
                writer,
                "$loginTag LOGIN ${quoteImapString(cleanEmail)} ${quoteImapString(cleanPassword)}"
            )
            val loginResp = readUntilTagged(reader, loginTag)
            val loginResult = loginResp.lastOrNull()?.line ?: ""
            if (!loginResult.startsWith("$loginTag OK", ignoreCase = true)) {
                throw IllegalStateException(loginResult.ifBlank { "IMAP login failed" })
            }

            val output = block(reader, writer)

            runCatching {
                val logoutTag = nextTag()
                sendCommand(writer, "$logoutTag LOGOUT")
                readUntilTagged(reader, logoutTag)
            }

            return output
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun sendCommand(writer: OutputStream, command: String) {
        writer.write("$command\r\n".toByteArray(StandardCharsets.UTF_8))
        writer.flush()
    }

    private fun readUntilTagged(reader: ImapStreamReader, tag: String): List<ImapResponse> {
        val list = ArrayList<ImapResponse>()
        while (true) {
            val resp = reader.readResponse()
            list.add(resp)
            if (resp.line.startsWith("$tag ", ignoreCase = true)) {
                break
            }
        }
        return list
    }

    private fun quoteImapString(value: String): String {
        val escaped = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        return "\"$escaped\""
    }

    private fun friendlyImapError(e: Exception): String {
        val msg = e.message ?: "Connection failed"
        return when {
            msg.contains("AUTHENTICATIONFAILED", ignoreCase = true) ||
                msg.contains("Invalid credentials", ignoreCase = true) ->
                "Login rejected. Make sure 2-Step Verification is ON and you are using a 16-char Google App Password (not your normal Gmail password)."
            msg.contains("Application-specific password", ignoreCase = true) ->
                "Google requires a 16-character App Password for IMAP access."
            msg.contains("Unable to resolve host", ignoreCase = true) ||
                msg.contains("UnknownHostException", ignoreCase = true) ->
                "Cannot reach IMAP server. Check your internet connection and IMAP host."
            msg.contains("timed out", ignoreCase = true) ->
                "Connection timed out while contacting IMAP server."
            else -> msg
        }
    }

    private data class ImapResponse(
        val line: String,
        val literals: List<ByteArray>
    )

    private class ImapStreamReader(private val input: BufferedInputStream) {

        fun readResponse(): ImapResponse {
            val lineBuilder = StringBuilder()
            val literals = ArrayList<ByteArray>()

            var currentLine = readRawLine()
                ?: throw IllegalStateException("IMAP server closed connection unexpectedly")
            lineBuilder.append(currentLine)

            while (true) {
                val literalMatch = Regex("""\{(\d+)\}$""").find(currentLine)
                if (literalMatch != null) {
                    val literalSize = literalMatch.groupValues[1].toIntOrNull() ?: 0
                    val literalBytes = readExactBytes(literalSize)
                    literals.add(literalBytes)
                    val continuation = readRawLine() ?: ""
                    lineBuilder.append(' ').append(continuation)
                    currentLine = continuation
                } else {
                    break
                }
            }

            return ImapResponse(lineBuilder.toString(), literals)
        }

        private fun readRawLine(): String? {
            val out = ByteArrayOutputStream()
            var readAny = false
            while (true) {
                val b = input.read()
                if (b == -1) {
                    return if (!readAny) null else out.toString("ISO-8859-1")
                }
                readAny = true
                if (b == '\n'.code) {
                    val bytes = out.toByteArray()
                    val len = if (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) {
                        bytes.size - 1
                    } else {
                        bytes.size
                    }
                    return String(bytes, 0, len, StandardCharsets.UTF_8)
                }
                out.write(b)
            }
        }

        private fun readExactBytes(count: Int): ByteArray {
            if (count <= 0) return ByteArray(0)
            val buffer = ByteArray(count)
            var offset = 0
            while (offset < count) {
                val read = input.read(buffer, offset, count - offset)
                if (read == -1) break
                offset += read
            }
            return if (offset == count) buffer else buffer.copyOf(offset)
        }
    }
}
