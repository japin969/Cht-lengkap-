package com.jayra.app.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

/**
 * Tests for the amba-react Reaction Saluran client (MockK-mocked
 * [ReactionSaluranApiService]): config-secret fetch, exact payload signing
 * (HMAC-SHA256 of timestamp+payload), X-Timestamp/X-Signature headers, JSON
 * body fields, and success/failure mapping.
 */
class ReactionSaluranApiTest {

    private val fixedSecret = "s3cr3t-test"
    private val fixedNow = 1_700_000_000_000L

    private fun repositoryWith(api: ReactionSaluranApiService) = ReactionSaluranRepository(
        api = api,
        moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build(),
        clock = { fixedNow }
    )

    private fun stubConfigOk(api: ReactionSaluranApiService) {
        coEvery { api.getConfig() } returns Response.success(ReactionConfigResponse(secret = fixedSecret))
    }

    private fun RequestBody.readUtf8(): String {
        val buffer = Buffer()
        writeTo(buffer)
        return buffer.readUtf8()
    }

    @Test
    fun signer_matchesKnownHmacSha256Vector() {
        // Well-known HMAC-SHA256 test vector (key="key").
        assertEquals(
            "f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8",
            ReactionSaluranSigner.hmacSha256Hex("key", "The quick brown fox jumps over the lazy dog")
        )
        assertEquals(
            ReactionSaluranSigner.hmacSha256Hex(fixedSecret, fixedNow.toString() + "{}"),
            ReactionSaluranSigner.sign(fixedSecret, fixedNow.toString(), "{}")
        )
    }

    @Test
    fun submit_fetchesConfigSignsExactPayloadAndPosts() = runBlocking {
        val api = mockk<ReactionSaluranApiService>()
        stubConfigOk(api)
        val timestampSlot = slot<String>()
        val signatureSlot = slot<String>()
        val bodySlot = slot<RequestBody>()
        coEvery {
            api.submitReaction(eq("application/json"), capture(timestampSlot), capture(signatureSlot), capture(bodySlot))
        } returns Response.success(ReactionSaluranResponse(success = true, message = "OK"))

        val result = repositoryWith(api).submit("https://whatsapp.com/channel/abc", "❤️,👍")

        assertTrue("expected success but was $result", result.isSuccess)
        assertEquals("OK", result.getOrNull())

        val payload = bodySlot.captured.readUtf8()
        assertTrue(payload, payload.contains(""""mode":"1""""))
        assertTrue(payload, payload.contains(""""link":"https://whatsapp.com/channel/abc""""))
        assertTrue(payload, payload.contains(""""emoji":"❤️,👍""""))
        assertTrue(payload, payload.contains(""""count":1"""))

        assertEquals(fixedNow.toString(), timestampSlot.captured)
        // Signature must be over timestamp + the exact payload bytes sent.
        assertEquals(
            ReactionSaluranSigner.sign(fixedSecret, timestampSlot.captured, payload),
            signatureSlot.captured
        )
    }

    @Test
    fun submit_configMissingSecret_failsWithoutPosting() = runBlocking {
        val api = mockk<ReactionSaluranApiService>(relaxed = true)
        coEvery { api.getConfig() } returns Response.success(ReactionConfigResponse(secret = null))

        val result = repositoryWith(api).submit("https://whatsapp.com/channel/abc", "🔥")

        assertTrue(result.isFailure)
        coVerify(exactly = 0) { api.submitReaction(any(), any(), any(), any()) }
    }

    @Test
    fun submit_serverRejected_mapsToFailureWithServerMessage() = runBlocking {
        val api = mockk<ReactionSaluranApiService>()
        stubConfigOk(api)
        coEvery { api.submitReaction(any(), any(), any(), any()) } returns
            Response.success(ReactionSaluranResponse(success = false, message = "link invalid"))

        val result = repositoryWith(api).submit("https://example.invalid/x", "🔥")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("link invalid") == true)
    }

    @Test
    fun submit_http500_mapsToFailure() = runBlocking {
        val api = mockk<ReactionSaluranApiService>()
        stubConfigOk(api)
        coEvery { api.submitReaction(any(), any(), any(), any()) } returns
            Response.error(500, "boom".toResponseBody("text/plain".toMediaType()))

        val result = repositoryWith(api).submit("https://whatsapp.com/channel/abc", "🔥")

        assertTrue(result.isFailure)
    }

    @Test
    fun submit_blankInput_failsWithoutCallingApi() = runBlocking {
        val api = mockk<ReactionSaluranApiService>(relaxed = true)

        val result = repositoryWith(api).submit("", "")

        assertTrue(result.isFailure)
        coVerify(exactly = 0) { api.getConfig() }
        coVerify(exactly = 0) { api.submitReaction(any(), any(), any(), any()) }
    }

    @Test
    fun request_serializesToExpectedJsonAndResponseParses() {
        val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        val json = moshi.adapter(ReactionSaluranRequest::class.java).toJson(
            ReactionSaluranRequest(mode = "1", link = "https://whatsapp.com/channel/abc", emoji = "🔥", count = 1)
        )
        assertTrue(json, json.contains(""""mode":"1""""))
        assertTrue(json, json.contains(""""link":"https://whatsapp.com/channel/abc""""))
        assertTrue(json, json.contains(""""emoji":"🔥""""))
        assertTrue(json, json.contains(""""count":1"""))

        val parsed = moshi.adapter(ReactionSaluranResponse::class.java)
            .fromJson("""{"success":true,"message":"OK","unknownField":123}""")
        assertEquals(true, parsed?.success)
        assertEquals("OK", parsed?.displayMessage)

        val config = moshi.adapter(ReactionConfigResponse::class.java)
            .fromJson("""{"secret":"abc123","extra":true}""")
        assertEquals("abc123", config?.secret)
    }
}
