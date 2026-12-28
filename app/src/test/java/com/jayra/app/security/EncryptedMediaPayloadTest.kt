package com.jayra.app.security

import android.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the media payload envelope used end-to-end:
 * sender builds it (EncryptedMediaHelper.encryptAndUpload), it travels inside
 * the Signal ciphertext, and the receiver parses/decrypts it. These tests cover
 * the parsing/validation half (the crypto is covered by E2eeRoundtripTest and
 * the upload path is integration-only).
 */
class EncryptedMediaPayloadTest {

    private fun payloadJson(keyB64: String, ivB64: String, url: String, type: String = "image", mime: String = "image/jpeg") =
        "{\"jayra_media\":1,\"type\":\"$type\",\"url\":\"$url\",\"key\":\"$keyB64\",\"iv\":\"$ivB64\",\"mime\":\"$mime\"}"

    private val key32 = Base64.encodeToString(ByteArray(32) { it.toByte() }, Base64.NO_WRAP)
    private val iv12 = Base64.encodeToString(ByteArray(12) { it.toByte() }, Base64.NO_WRAP)

    @Test
    fun `parses valid media envelope`() {
        val payload = EncryptedMediaHelper.parseMediaPayload(
            payloadJson(key32, iv12, "https://tmpfiles.org/dl/abc/photo.enc")
        )
        assertTrue(payload != null)
        assertEquals("image", payload!!.type)
        assertEquals("https://tmpfiles.org/dl/abc/photo.enc", payload.url)
        assertEquals(key32, payload.keyBase64)
        assertEquals(iv12, payload.ivBase64)
        assertEquals("image/jpeg", payload.mime)
    }

    @Test
    fun `parses video envelope with default mp4 mime`() {
        val payload = EncryptedMediaHelper.parseMediaPayload(
            payloadJson(key32, iv12, "https://tmpfiles.org/dl/abc/v.enc", type = "video")
        )
        assertTrue(payload != null)
        assertEquals("video", payload!!.type)
        assertEquals("video/mp4", payload.mime)
    }

    @Test
    fun `rejects missing fields`() {
        assertNull(EncryptedMediaHelper.parseMediaPayload("{\"jayra_media\":1,\"url\":\"u\",\"key\":\"k\"}"))
        assertNull(EncryptedMediaHelper.parseMediaPayload("{\"jayra_media\":1,\"url\":\"\",\"key\":\"k\",\"iv\":\"i\"}"))
        assertNull(EncryptedMediaHelper.parseMediaPayload("not json at all"))
        assertNull(EncryptedMediaHelper.parseMediaPayload("{\"jayra_media\":0,\"url\":\"u\",\"key\":\"k\",\"iv\":\"i\"}"))
    }

    @Test
    fun `rejects wrong key and iv lengths`() {
        // IV must be 12 bytes (96-bit GCM nonce), key 32 bytes (AES-256).
        assertNull(EncryptedMediaHelper.parseMediaPayload(
            payloadJson(key32, Base64.encodeToString(ByteArray(8), Base64.NO_WRAP), "u")
        ))
        assertNull(EncryptedMediaHelper.parseMediaPayload(
            payloadJson(Base64.encodeToString(ByteArray(16), Base64.NO_WRAP), iv12, "u")
        ))
        assertNull(EncryptedMediaHelper.parseMediaPayload(
            payloadJson("not-base64!!", iv12, "u")
        ))
    }

    @Test
    fun `rejects ciphertext-looking garbage as media`() {
        // A normal text message that happens to contain the token must not be
        // rendered as a media bubble.
        assertNull(EncryptedMediaHelper.parseMediaPayload("cek \"jayra_media\" di sini"))
        assertNull(EncryptedMediaHelper.parseMediaPayload("{\"jayra_media\":2}"))
    }
}