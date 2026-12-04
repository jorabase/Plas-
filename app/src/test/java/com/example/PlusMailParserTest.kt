package com.example

import com.example.data.imap.MimeParser
import com.example.data.local.CachedEmailEntity
import com.example.data.repository.PlusMailRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlusMailParserTest {

    @Test
    fun parsesMultipartEmailAndExtractsOtpAndVerificationLink() {
        val raw = """
            From: "Example Auth" <no-reply@example.com>
            To: user+shop42@gmail.com
            Delivered-To: user+shop42@gmail.com
            Subject: =?UTF-8?B?WW91ciBMT0dJTiBPVFAgY29kZQ==?=
            Date: Thu, 3 Dec 2026 21:30:00 +0600
            Content-Type: multipart/alternative; boundary="bnd123"

            --bnd123
            Content-Type: text/plain; charset="UTF-8"

            Hello! Your verification code is 492817.
            Or confirm here: https://example.com/verify?token=abc123

            --bnd123
            Content-Type: text/html; charset="UTF-8"

            <p>Your code is <b>492817</b></p>
            --bnd123--
        """.trimIndent().replace("\n", "\r\n")

        val parsed = MimeParser.parseRawEmail(raw.toByteArray(Charsets.ISO_8859_1))

        assertEquals("Example Auth", parsed.fromName)
        assertEquals("no-reply@example.com", parsed.fromAddress)
        assertEquals("user+shop42@gmail.com", parsed.deliveredTo)
        assertEquals("Your LOGIN OTP code", parsed.subject)
        assertEquals("492817", parsed.detectedOtp)
        assertEquals("https://example.com/verify?token=abc123", parsed.verificationUrl)
    }

    @Test
    fun matchesGmailAliasIgnoringDotsAndCase() {
        val email = CachedEmailEntity(
            uid = 10L,
            messageId = "<1@test>",
            fromAddress = "sender@site.com",
            fromName = "Site",
            toAddress = "Undisclosed recipients",
            deliveredTo = "U.Ser+Daraz@googlemail.com",
            subject = "OTP",
            dateHeader = "",
            receivedTimestamp = 1000L,
            snippet = "123456",
            textBody = "123456",
            detectedOtp = "123456",
            verificationUrl = null
        )

        assertTrue(PlusMailRepository.isPlusMailAddress(email.deliveredTo))
        assertTrue(PlusMailRepository.matchesAlias(email, "user+daraz@gmail.com"))
    }

    @Test
    fun decodesHexEntitiesStripsCommentsAndExtractsHyphenatedOtp() {
        val html = """
            <!-- hidden tracking comment -->
            <div>It&#x2019;s your security&ndash;alert.</div>
            <p>Here&rsquo;s your verification code: <b>482-910</b>&#8203;</p>
        """.trimIndent()

        val readable = MimeParser.htmlToReadableText(html)
        assertFalse(readable.contains("hidden tracking comment"))
        assertTrue(readable.contains("It’s your security-alert."))
        assertTrue(readable.contains("Here's your verification code: 482-910"))
        assertEquals("482910", MimeParser.extractOtp(readable))
        assertEquals("G-739104", MimeParser.extractOtp("Your Google verification code: G-739104"))
    }

    @Test
    fun generatesDotVariantAndDetectsSpamFolderUid() {
        val variant = PlusMailRepository.randomDotVariant("noboaiotp")
        assertEquals("noboaiotp", variant.replace(".", ""))
        assertTrue(variant.contains("."))

        assertTrue(PlusMailRepository.isFromSpamFolder(-15L))
        assertFalse(PlusMailRepository.isFromSpamFolder(15L))
    }
}
