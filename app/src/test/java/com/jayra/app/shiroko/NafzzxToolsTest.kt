package com.jayra.app.shiroko

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking

const val NAFZZX_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class NafzzxToolsTest {

    @Test
    fun `generateRandomCredentials matches JS format`() = runBlocking<Unit> {
        val tools = NafzzxTools("https://example.com", OkHttpClient())
        for (i in 1..50) {
            val c = tools.generateRandomCredentials()
            assertTrue(Regex("^vamz_[a-z0-9_]{7}_\\d{3}$").matches(c.username))
            assertTrue(c.username.length <= 20)
            assertTrue(Regex("^pass_[a-z0-9]{10}$").matches(c.password))
            assertEquals(15, c.password.length)
            assertNotEquals("run $i", c.username, tools.generateRandomCredentials().username)
        }
    }

    @Test
    fun `register sends POST with JSON body and UA, returns account`() = runBlocking<Unit> {
        val server = MockWebServer()
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody("""{"logged_in":true,"username":"vamz_abc_123","api_key":"ak-123","limit":5,"base_url":"https://nafzzxdevv.surnxuesk.biz.id"}"""))
        val tools = NafzzxTools(server.url("/").toString().removeSuffix("/"), OkHttpClient())
        try {
            val acc = tools.register("user1", "pass1")
            val req = server.takeRequest()!!
            assertEquals("POST", req.method)
            assertEquals("/auth/register", req.path)
            assertEquals("application/json; charset=utf-8", req.getHeader("Content-Type"))
            assertEquals(NAFZZX_UA, req.getHeader("User-Agent"))
            val rawBody = req.body?.readUtf8() ?: ""
            assertTrue(rawBody.contains("\"username\":\"user1\""))
            assertTrue(rawBody.contains("\"password\":\"pass1\""))
            assertEquals("vamz_abc_123", acc.username)
            assertEquals("ak-123", acc.apiKey)
            assertEquals(5, acc.limit)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `register throws on failure`() = runBlocking<Unit> {
        val server = MockWebServer()
        server.enqueue(MockResponse()
            .setResponseCode(400)
            .setHeader("Content-Type", "application/json")
            .setBody("""{"message":"username sudah dipakai"}"""))
        val tools = NafzzxTools(server.url("/").toString().removeSuffix("/"), OkHttpClient())
        try {
            val e = assertFailsWith<NafzzxException> { tools.register("u", "p") }
            assertTrue(e.message.orEmpty().contains("username sudah dipakai"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `vote builds query params and returns channel_polling_vote`() = runBlocking<Unit> {
        val server = MockWebServer()
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody("""{"status":true,"message":"Vote berhasil","limit":3}"""))
        val tools = NafzzxTools(server.url("/").toString().removeSuffix("/"), OkHttpClient())
        try {
            val result = tools.vote("https://whatsapp.com/channel/123/1", "Opsi 1", "my-api-key")
            val req = server.takeRequest()!!
            assertEquals("GET", req.method)
            assertTrue(req.path.orEmpty().startsWith("/api/vote?"))
            assertEquals(NAFZZX_UA, req.getHeader("User-Agent"))
            assertNull(req.getHeader("Content-Type"))
            // query params
            assertTrue(req.path.orEmpty().contains("key=my-api-key"))
            assertTrue(req.path.orEmpty().contains("url="))
            assertTrue(req.path.orEmpty().contains("pesan=Opsi+1") || req.path.orEmpty().contains("pesan=Opsi%201"))
            assertEquals(true, result.status)
            assertEquals("channel_polling_vote", result.action)
            assertEquals("Vote berhasil", result.message)
            assertEquals("https://whatsapp.com/channel/123/1", result.data["target_url"])
            assertEquals("Opsi 1", result.data["selected_option"])
            assertEquals(3, result.data["limit"])
            assertNull(result.account)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `vote validates required params`() = runBlocking<Unit> {
        val tools = NafzzxTools("https://example.com", OkHttpClient())
        assertFailsWith<NafzzxException> { tools.vote("", "a") }
        assertFailsWith<NafzzxException> { tools.vote("http://x", "") }
        assertFailsWith<NafzzxException> { tools.vote("", "") }
    }

    @Test
    fun `react uses api rch and returns channel_message_reaction`() = runBlocking<Unit> {
        val server = MockWebServer()
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody("""{"status":true,"message":"Reaction OK","limit":2}"""))
        val tools = NafzzxTools(server.url("/").toString().removeSuffix("/"), OkHttpClient())
        try {
            val result = tools.react("https://whatsapp.com/channel/123/1", "🔥", "key-x")
            val req = server.takeRequest()!!
            assertEquals("GET", req.method)
            assertTrue(req.path.orEmpty().startsWith("/api/rch?"))
            assertTrue(req.path.orEmpty().contains("key=key-x"))
            assertTrue(req.path.orEmpty().contains("reaction="))
            assertEquals(NAFZZX_UA, req.getHeader("User-Agent"))
            assertEquals(true, result.status)
            assertEquals("channel_message_reaction", result.action)
            assertEquals("Reaction OK", result.message)
            assertEquals("🔥", result.data["reaction_emoji"])
            assertEquals(2, result.data["limit"])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `react validates required params`() = runBlocking<Unit> {
        val tools = NafzzxTools("https://example.com", OkHttpClient())
        assertFailsWith<NafzzxException> { tools.react("", "🔥") }
        assertFailsWith<NafzzxException> { tools.react("http://x", "") }
    }

    @Test
    fun `amGen posts key and customOrderId`() = runBlocking<Unit> {
        val server = MockWebServer()
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody("""{"success":true,"message":"Berhasil","email":"a@b.c","inboxLink":"https://inbox/x","limit":1}"""))
        val tools = NafzzxTools(server.url("/").toString().removeSuffix("/"), OkHttpClient())
        try {
            val result = tools.amGen("Order-1", "key-am")
            val req = server.takeRequest()!!
            assertEquals("POST", req.method)
            assertEquals("/api/am/generate", req.path)
            assertEquals("application/json; charset=utf-8", req.getHeader("Content-Type"))
            val rawBody = req.body?.readUtf8() ?: ""
            assertTrue(rawBody.contains("\"key\":\"key-am\""))
            assertTrue(rawBody.contains("\"customOrderId\":\"Order-1\""))
            assertEquals(true, result.status)
            assertEquals("am_account_generate", result.action)
            assertEquals("a@b.c", result.data["email"])
            assertEquals("Order-1", result.data["customOrderId"])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `ensureApiKey uses provided key without registering`() = runBlocking<Unit> {
        val server = MockWebServer()
        val tools = NafzzxTools(server.url("/").toString().removeSuffix("/"), OkHttpClient())
        val auth = tools.ensureApiKey("existing-key")
        assertEquals("existing-key", auth.apiKey)
        assertNull(auth.account)
        assertEquals(0, server.requestCount)
    }
}
