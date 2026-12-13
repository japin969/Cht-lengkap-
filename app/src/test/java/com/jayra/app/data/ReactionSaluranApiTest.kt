package com.jayra.app.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

/**
 * Tests for the Reaction Saluran endpoint client using a MockK-mocked
 * [ReactionSaluranApiService]: verifies the fingerprint header/body pairing,
 * JSON body fields (url/emojis/deviceFingerprint/turnstileToken), token
 * formats, and success/failure mapping. (MockWebServer is intentionally not
 * used: it would require a new test dependency download.)
 */
class ReactionSaluranApiTest {

    private val fixedFingerprint = "0123456789abcdef0123456789abcdef"
    private val fixedToken = "aaaa1111.bbbb2222.cccc3333"

    private fun repositoryWith(api: ReactionSaluranApiService) = ReactionSaluranRepository(
        api = api,
        fingerprintGenerator = { fixedFingerprint },
        tokenGenerator = { fixedToken }
    )

    @Test
    fun submit_sendsMatchingFingerprintHeaderAndBodyFields() = runBlocking {
        val api = mockk<ReactionSaluranApiService>()
        val headerSlot = slot<String>()
        val bodySlot = slot<ReactionSaluranRequest>()
        coEvery {
            api.submitReaction(any(), capture(headerSlot), capture(bodySlot))
        } returns Response.success(ReactionSaluranResponse(success = true, message = "OK"))

        val result = repositoryWith(api).submit("https://whatsapp.com/channel/abc", "❤️,👍")

        assertTrue("expected success but was $result", result.isSuccess)
        assertEquals("OK", result.getOrNull())
        assertEquals(fixedFingerprint, headerSlot.captured)
        assertEquals(fixedFingerprint, bodySlot.captured.deviceFingerprint)
        assertEquals("https://whatsapp.com/channel/abc", bodySlot.captured.url)
        assertEquals("❤️,👍", bodySlot.captured.emojis)
        assertEquals(fixedToken, bodySlot.captured.turnstileToken)
    }

    @Test
    fun request_serializesToExpectedJson() {
        val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        val adapter = moshi.adapter(ReactionSaluranRequest::class.java)

        val json = adapter.toJson(
            ReactionSaluranRequest(
                url = "https://whatsapp.com/channel/abc",
                deviceFingerprint = fixedFingerprint,
                emojis = "🔥",
                turnstileToken = fixedToken
            )
        )

        assertTrue(json, json.contains(""""url":"https://whatsapp.com/channel/abc""""))
        assertTrue(json, json.contains(""""deviceFingerprint":"$fixedFingerprint""""))
        assertTrue(json, json.contains(""""emojis":"🔥""""))
        assertTrue(json, json.contains(""""turnstileToken":"$fixedToken""""))

        // And the response parses back.
        val parsed = moshi.adapter(ReactionSaluranResponse::class.java)
            .fromJson("""{"success":true,"message":"OK","unknownField":123}""")
        assertEquals(true, parsed?.success)
        assertEquals("OK", parsed?.displayMessage)
    }

    @Test
    fun submit_serverRejected_mapsToFailureWithServerMessage() = runBlocking {
        val api = mockk<ReactionSaluranApiService>()
        coEvery { api.submitReaction(any(), any(), any()) } returns
            Response.success(ReactionSaluranResponse(success = false, message = "link invalid"))

        val result = repositoryWith(api).submit("https://example.invalid/x", "🔥")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("link invalid") == true)
    }

    @Test
    fun submit_http500_mapsToFailure() = runBlocking {
        val api = mockk<ReactionSaluranApiService>()
        coEvery { api.submitReaction(any(), any(), any()) } returns
            Response.error(500, "boom".toResponseBody("text/plain".toMediaType()))

        val result = repositoryWith(api).submit("https://whatsapp.com/channel/abc", "🔥")

        assertTrue(result.isFailure)
    }

    @Test
    fun submit_blankInput_failsWithoutCallingApi() = runBlocking {
        val api = mockk<ReactionSaluranApiService>(relaxed = true)

        val result = repositoryWith(api).submit("", "")

        assertTrue(result.isFailure)
        coVerify(exactly = 0) { api.submitReaction(any(), any(), any()) }
    }

    @Test
    fun tokenGenerators_produceExpectedFormats() {
        val fingerprint = ReactionSaluranTokens.generateDeviceFingerprint()
        assertTrue(fingerprint, fingerprint.matches(Regex("[0-9a-f]{32}")))

        val token = ReactionSaluranTokens.generateTurnstileToken()
        assertTrue(token, token.matches(Regex("[0-9a-f]+\\.[0-9a-f]+\\.[0-9a-f]+")))
        val segments = token.split(".")
        assertEquals(3, segments.size)
        assertEquals(40, segments[0].length)
        assertEquals(40, segments[1].length)
        assertEquals(20, segments[2].length)
    }
}
