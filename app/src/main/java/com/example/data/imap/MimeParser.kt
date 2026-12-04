package com.example.data.imap

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Locale

data class ParsedEmail(
    val messageId: String,
    val fromName: String,
    val fromAddress: String,
    val toAddress: String,
    val deliveredTo: String,
    val subject: String,
    val dateHeader: String,
    val receivedTimestamp: Long,
    val textBody: String,
    val snippet: String,
    val detectedOtp: String?,
    val verificationUrl: String?
)

object MimeParser {

    private val ENCODED_WORD_REGEX = Regex("""=\?([^?]+)\?([BbQq])\?([^?]+)\?=""")
    private val EMAIL_ANGLE_REGEX = Regex("""<([^<>@\s]+@[^<>@\s]+)>""")
    private val EMAIL_PLAIN_REGEX = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    private val BOUNDARY_REGEX = Regex("""boundary\s*=\s*"?([^";\s]+)"?""", RegexOption.IGNORE_CASE)
    private val CHARSET_REGEX = Regex("""charset\s*=\s*"?([^";\s]+)"?""", RegexOption.IGNORE_CASE)

    private val OTP_KEYWORD_HYPHEN_REGEX = Regex(
        """(?i)(?:otp|code|passcode|pin|verification(?:\s+code)?|security\s+code|confirm(?:ation)?|token)[^\dA-Za-z\n]{0,24}\b([A-Z]?-?\d{3}[-\s]?\d{3}|\d{4,8})\b"""
    )
    private val OTP_TRAILING_REGEX = Regex(
        """(?i)\b(\d{4,8})\b[^\d\n]{0,24}(?:is your|verification|otp|code|passcode|pin)"""
    )
    private val STANDALONE_6_DIGIT_REGEX = Regex("""(?<!\d)(\d{6})(?!\d)""")
    private val VERIFY_URL_REGEX = Regex(
        """https?://[^\s<>"')\]]+(?:verify|confirm|activate|token|auth|magic|code|otp|login|signin)[^\s<>"')\]]*""",
        RegexOption.IGNORE_CASE
    )
    private val ANY_HTTPS_URL_REGEX = Regex("""https?://[^\s<>"')\]]+""", RegexOption.IGNORE_CASE)

    private val DATE_FORMATS = listOf(
        "EEE, d MMM yyyy HH:mm:ss Z",
        "d MMM yyyy HH:mm:ss Z",
        "EEE, d MMM yyyy HH:mm:ss z",
        "EEE, d MMM yyyy HH:mm Z",
        "yyyy-MM-dd'T'HH:mm:ssZ"
    )

    fun parseRawEmail(rawBytes: ByteArray): ParsedEmail {
        val rawString = rawBytes.toString(StandardCharsets.ISO_8859_1)
        val splitIdx = findHeaderBodySplit(rawString)
        val headerBlock = if (splitIdx >= 0) rawString.substring(0, splitIdx) else rawString
        val bodyBlock = if (splitIdx >= 0) rawString.substring(splitIdx).trimStart('\r', '\n') else ""

        val headers = parseHeaders(headerBlock)
        val fromRaw = decodeHeaderWords(headers["from"].orEmpty())
        val (fromName, fromAddress) = parseSender(fromRaw)

        val toRaw = decodeHeaderWords(headers["to"].orEmpty())
        val toAddress = extractFirstEmail(toRaw).ifBlank { toRaw.trim() }

        val deliveredToRaw = headers["delivered-to"]
            ?: headers["x-original-to"]
            ?: headers["x-delivered-to"]
            ?: ""
        val deliveredTo = extractFirstEmail(deliveredToRaw).ifBlank { toAddress }

        val subject = decodeHeaderWords(headers["subject"].orEmpty()).ifBlank { "(No Subject)" }
        val dateHeader = headers["date"].orEmpty().trim()
        val messageId = headers["message-id"].orEmpty().trim()
        val receivedTs = parseRfc2822Date(dateHeader)

        val contentType = headers["content-type"].orEmpty()
        val transferEncoding = headers["content-transfer-encoding"].orEmpty()

        val extractedBody = extractBestTextBody(
            body = bodyBlock,
            contentType = contentType,
            transferEncoding = transferEncoding
        ).trim()

        val cleanBody = extractedBody.ifBlank { "(Empty message body)" }
        val snippet = cleanBody
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(150)

        val otp = extractOtp("$subject\n$cleanBody")
        val verifyUrl = VERIFY_URL_REGEX.find(cleanBody)?.value
            ?: ANY_HTTPS_URL_REGEX.find(cleanBody)?.value?.takeIf {
                it.length in 18..320 && !it.endsWith(".png", true) && !it.endsWith(".jpg", true)
            }

        return ParsedEmail(
            messageId = messageId,
            fromName = fromName,
            fromAddress = fromAddress,
            toAddress = toAddress,
            deliveredTo = deliveredTo,
            subject = subject,
            dateHeader = dateHeader,
            receivedTimestamp = receivedTs,
            textBody = cleanBody,
            snippet = snippet,
            detectedOtp = otp,
            verificationUrl = verifyUrl
        )
    }

    private fun findHeaderBodySplit(raw: String): Int {
        val crlfSplit = raw.indexOf("\r\n\r\n")
        if (crlfSplit >= 0) return crlfSplit + 4
        val lfSplit = raw.indexOf("\n\n")
        if (lfSplit >= 0) return lfSplit + 2
        return -1
    }

    private fun parseHeaders(headerBlock: String): Map<String, String> {
        val unfolded = headerBlock
            .replace("\r\n", "\n")
            .replace(Regex("""\n[ \t]+"""), " ")
        val result = LinkedHashMap<String, String>()
        for (line in unfolded.split('\n')) {
            val colon = line.indexOf(':')
            if (colon > 0) {
                val key = line.substring(0, colon).trim().lowercase(Locale.ROOT)
                val value = line.substring(colon + 1).trim()
                if (!result.containsKey(key)) {
                    result[key] = value
                }
            }
        }
        return result
    }

    private fun extractBestTextBody(
        body: String,
        contentType: String,
        transferEncoding: String,
        depth: Int = 0
    ): String {
        if (depth > 5) return ""
        val lowerCt = contentType.lowercase(Locale.ROOT)

        if (lowerCt.contains("multipart/")) {
            val boundary = BOUNDARY_REGEX.find(contentType)?.groupValues?.getOrNull(1)
            if (!boundary.isNullOrBlank()) {
                val delimiter = "--$boundary"
                val parts = body.split(delimiter)
                var plainCandidate = ""
                var htmlCandidate = ""

                for (rawPart in parts) {
                    val trimmed = rawPart.trimStart('\r', '\n')
                    if (trimmed.isEmpty() || trimmed.startsWith("--")) continue
                    val partSplit = findHeaderBodySplit(trimmed)
                    if (partSplit < 0) continue

                    val partHeaders = parseHeaders(trimmed.substring(0, partSplit))
                    val partBody = trimmed.substring(partSplit).trimStart('\r', '\n')
                        .trimEnd('\r', '\n')
                    val partCt = partHeaders["content-type"] ?: "text/plain"
                    val partEnc = partHeaders["content-transfer-encoding"] ?: ""
                    val lowerPartCt = partCt.lowercase(Locale.ROOT)

                    when {
                        lowerPartCt.contains("multipart/") -> {
                            val nested = extractBestTextBody(partBody, partCt, partEnc, depth + 1)
                            if (nested.isNotBlank() && plainCandidate.isBlank()) {
                                plainCandidate = nested
                            }
                        }
                        lowerPartCt.contains("text/plain") && plainCandidate.isBlank() -> {
                            plainCandidate = decodePartBody(partBody, partCt, partEnc)
                        }
                        lowerPartCt.contains("text/html") && htmlCandidate.isBlank() -> {
                            htmlCandidate = htmlToReadableText(decodePartBody(partBody, partCt, partEnc))
                        }
                    }
                }
                return plainCandidate.ifBlank { htmlCandidate }
            }
        }

        val decoded = decodePartBody(body, contentType, transferEncoding)
        return if (lowerCt.contains("text/html")) {
            htmlToReadableText(decoded)
        } else {
            decoded
        }
    }

    private fun decodePartBody(body: String, contentType: String, transferEncoding: String): String {
        val charsetName = CHARSET_REGEX.find(contentType)?.groupValues?.getOrNull(1) ?: "UTF-8"
        val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(StandardCharsets.UTF_8)
        val enc = transferEncoding.trim().lowercase(Locale.ROOT)

        return when (enc) {
            "base64" -> {
                val bytes = decodeBase64(body) ?: return body
                String(bytes, charset)
            }
            "quoted-printable" -> {
                val bytes = decodeQuotedPrintable(body)
                String(bytes, charset)
            }
            else -> {
                String(body.toByteArray(StandardCharsets.ISO_8859_1), charset)
            }
        }
    }

    private fun decodeBase64(input: String): ByteArray? {
        val out = ByteArrayOutputStream()
        var buffer = 0
        var bitsCollected = 0
        for (ch in input) {
            val val6 = when (ch) {
                in 'A'..'Z' -> ch - 'A'
                in 'a'..'z' -> ch - 'a' + 26
                in '0'..'9' -> ch - '0' + 52
                '+' -> 62
                '/' -> 63
                '=' -> break
                ' ', '\r', '\n', '\t' -> continue
                else -> return null
            }
            buffer = (buffer shl 6) or val6
            bitsCollected += 6
            if (bitsCollected >= 8) {
                bitsCollected -= 8
                out.write((buffer shr bitsCollected) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    private fun decodeQuotedPrintable(input: String): ByteArray {
        val normalized = input.replace("\r\n", "\n")
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < normalized.length) {
            val ch = normalized[i]
            if (ch == '=') {
                if (i + 1 < normalized.length && normalized[i + 1] == '\n') {
                    i += 2
                    continue
                }
                if (i + 2 < normalized.length) {
                    val hex = normalized.substring(i + 1, i + 3)
                    val byteVal = hex.toIntOrNull(16)
                    if (byteVal != null) {
                        out.write(byteVal)
                        i += 3
                        continue
                    }
                }
            }
            out.write(ch.code and 0xFF)
            i++
        }
        return out.toByteArray()
    }

    fun decodeHeaderWords(input: String): String {
        if (!input.contains("=?")) return input.trim()
        val collapsed = input.replace(Regex("""\?=\s+=\?"""), "?==?")
        return ENCODED_WORD_REGEX.replace(collapsed) { match ->
            val charsetName = match.groupValues[1]
            val encoding = match.groupValues[2].uppercase(Locale.ROOT)
            val payload = match.groupValues[3]
            val charset = runCatching { Charset.forName(charsetName) }
                .getOrDefault(StandardCharsets.UTF_8)
            when (encoding) {
                "B" -> {
                    val bytes = decodeBase64(payload) ?: return@replace match.value
                    String(bytes, charset)
                }
                "Q" -> {
                    val qPayload = payload.replace('_', ' ')
                    String(decodeQuotedPrintable(qPayload), charset)
                }
                else -> match.value
            }
        }.trim()
    }

    fun htmlToReadableText(html: String): String {
        var text = html
            .replace(Regex("""(?is)<style[^>]*>.*?</style>"""), "")
            .replace(Regex("""(?is)<script[^>]*>.*?</script>"""), "")
            .replace(Regex("""(?is)<head[^>]*>.*?</head>"""), "")
            .replace(Regex("""(?is)<!--.*?-->"""), "")
            .replace(Regex("""(?i)<br\s*/?>"""), "\n")
            .replace(Regex("""(?i)</(p|div|tr|li|h[1-6]|table)>"""), "\n")
            .replace(Regex("""(?i)<li[^>]*>"""), "• ")
            .replace(Regex("""(?is)<a[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""")) { m ->
                val url = m.groupValues[1]
                val label = m.groupValues[2].replace(Regex("""<[^>]+>"""), "").trim()
                if (label.isBlank() || label == url) url else "$label ($url)"
            }
            .replace(Regex("""<[^>]+>"""), " ")

        text = text
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&ndash;", "-")
            .replace("&mdash;", "—")
            .replace("&rsquo;", "'")
            .replace("&ldquo;", "\"")
            .replace("&rdquo;", "\"")
            .replace(Regex("""&#x([0-9a-fA-F]+);""")) { m ->
                val cp = m.groupValues[1].toIntOrNull(16)
                if (cp != null && cp in 32..0x10FFFF) String(Character.toChars(cp)) else ""
            }
            .replace(Regex("""&#(\d+);""")) { m ->
                val cp = m.groupValues[1].toIntOrNull()
                if (cp != null && cp in 32..0x10FFFF) String(Character.toChars(cp)) else ""
            }
            .replace("\u200B", "")
            .replace("\u200C", "")
            .replace("\uFEFF", "")

        return text
            .lines()
            .map { it.replace(Regex("""[ \t]+"""), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
            .trim()
    }

    fun extractOtp(text: String): String? {
        OTP_KEYWORD_HYPHEN_REGEX.find(text)?.groupValues?.getOrNull(1)?.let { raw ->
            val cleaned = raw.replace(" ", "").trim()
            if (cleaned.any { it.isDigit() }) {
                val digitsOnly = cleaned.filter { it.isDigit() }
                if (digitsOnly.length == 6 && cleaned.contains("-") && !cleaned.startsWith("G-")) {
                    return digitsOnly
                }
                return cleaned
            }
        }
        OTP_TRAILING_REGEX.find(text)?.groupValues?.getOrNull(1)?.let { return it }
        return STANDALONE_6_DIGIT_REGEX.findAll(text)
            .map { it.groupValues[1] }
            .firstOrNull { candidate ->
                val n = candidate.toIntOrNull() ?: return@firstOrNull false
                n !in 190000..210099
            }
    }

    private fun parseSender(fromRaw: String): Pair<String, String> {
        val email = extractFirstEmail(fromRaw)
        val name = fromRaw
            .replace(Regex("""<[^>]+>"""), "")
            .replace("\"", "")
            .trim()
            .ifBlank { email.substringBefore("@") }
        return name to (email.ifBlank { fromRaw.trim() })
    }

    fun extractFirstEmail(input: String): String {
        EMAIL_ANGLE_REGEX.find(input)?.groupValues?.getOrNull(1)?.let {
            return it.trim().lowercase(Locale.ROOT)
        }
        return EMAIL_PLAIN_REGEX.find(input)?.value?.trim()?.lowercase(Locale.ROOT) ?: ""
    }

    private fun parseRfc2822Date(dateStr: String): Long {
        if (dateStr.isBlank()) return System.currentTimeMillis()
        val cleaned = dateStr.replace(Regex("""\([^)]*\)"""), "").trim()
        for (pattern in DATE_FORMATS) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                val parsed = sdf.parse(cleaned)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return System.currentTimeMillis()
    }
}
