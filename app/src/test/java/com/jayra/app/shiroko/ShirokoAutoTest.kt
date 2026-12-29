package com.jayra.app.shiroko

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ShirokoAutoTest {

    private lateinit var context: Context
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.filesDir.resolve(".shiroko_pool.json").delete()
        server = MockWebServer()
        server.start()
    }

    private fun baseUrl() = server.url("/").toString().removeSuffix("/")

    private fun newShiroko() = ShirokoAuto(context, baseUrl())

    @Test
    fun genUsernameFormat() = runBlocking<Unit> {
        val s = newShiroko()
        for (i in 1..20) {
            val u = s.genUsername()
            assertTrue(u.startsWith("sw"), "username=$u")
            assertTrue(u.length in 6..20, "username=$u len")
            assertTrue(Regex("^sw[0-9a-z]+$").matches(u), "username=$u charset")
        }
    }

    @Test
    fun genPasswordFormat() = runBlocking<Unit> {
        val s = newShiroko()
        for (i in 1..20) {
            val p = s.genPassword()
            assertEquals(16, p.length) // 12 bytes base64url no padding
            assertTrue(Regex("^[A-Za-z0-9_-]{16}$").matches(p))
        }
    }

    @Test
    fun costLookup() = runBlocking<Unit> {
        assertEquals(1, SHIROKO_COST["react"])
        assertEquals(1, SHIROKO_COST["react2"])
        assertEquals(1, SHIROKO_COST["vote"])
        assertEquals(1, SHIROKO_COST["vote2"])
        assertEquals(2, SHIROKO_COST["combo"])
        assertEquals(2, SHIROKO_COST["combovote"])
    }

    @Test
    fun runValidatesKind() = runBlocking<Unit> {
        val s = newShiroko()
        val e = assertFailsWith<ShirokoException> { s.run("bogus", "http://x", "") }
        assertTrue(e.message!!.contains("kind harus:"))
    }

    @Test
    fun runValidatesVoteRest() = runBlocking<Unit> {
        val s = newShiroko()
        val e = assertFailsWith<ShirokoException> { s.run("vote", "http://x", "c") }
        assertTrue(e.message!!.contains("vote butuh a atau b"))
    }

    @Test
    fun loginAccountPostsBodyAndHeaders() = runBlocking<Unit> {
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody("""{"token":"tok-1","me":{"username":"u1","react":{"left":3,"unlimited":false,"max":5}}}"""))
        val s = newShiroko()
        val acc = mutableMapOf<String, Any?>("username" to "u1", "password" to "p1")
        val result = s.loginAccount(acc)
        val req = server.takeRequest()!!
        assertEquals("POST", req.method)
        assertEquals("/api/auth/login", req.path)
        assertEquals("application/json; charset=utf-8", req.getHeader("Content-Type"))
        assertEquals("web", req.getHeader("X-Shiroko"))
        assertEquals("application/json", req.getHeader("Accept"))
        assertNull(req.getHeader("Authorization"))
        val body = org.json.JSONObject(req.body!!.readUtf8())
        assertEquals("u1", body.getString("username"))
        assertEquals("p1", body.getString("password"))
        assertEquals("tok-1", result["token"])
        assertEquals("u1", (result["me"] as? Map<*, *>)?.get("username"))
    }

    @Test
    fun callAddsAuthorizationWhenTokenPresent() = runBlocking<Unit> {
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody("""{"username":"u1","react":{"left":1,"unlimited":false,"max":5}}"""))
        val s = newShiroko()
        val acc = mutableMapOf<String, Any?>("username" to "u1", "password" to "p1", "token" to "abcd-token")
        val me = s.refresh(acc)
        val req = server.takeRequest()!!
        assertEquals("GET", req.method)
        assertEquals("/api/me", req.path)
        assertEquals("Bearer abcd-token", req.getHeader("Authorization"))
        assertNotNull(me)
    }

    @Test
    fun nonOkThrowsWithStatusAndData() = runBlocking<Unit> {
        server.enqueue(MockResponse()
            .setResponseCode(403)
            .setHeader("Content-Type", "application/json")
            .setBody("""{"error":"account blocked","react":{"left":0,"unlimited":false,"max":5}}"""))
        val s = newShiroko()
        val acc = mutableMapOf<String, Any?>("username" to "u1", "password" to "p1")
        val e = assertFailsWith<ShirokoException> { s.loginAccount(acc) }
        assertEquals(403, e.status)
        assertEquals("account blocked", e.data!!["error"])
    }

    @Test
    fun nonJsonBodyBecomesRaw() = runBlocking<Unit> {
        server.enqueue(MockResponse()
            .setResponseCode(500)
            .setHeader("Content-Type", "text/plain")
            .setBody("internal error"))
        val s = newShiroko()
        val acc = mutableMapOf<String, Any?>("username" to "u1", "password" to "p1")
        val e = assertFailsWith<ShirokoException> { s.loginAccount(acc) }
        assertEquals(500, e.status)
        assertEquals("internal error", e.data!!["raw"])
    }

    @Test
    fun retry429Once() = runBlocking<Unit> {
        server.enqueue(MockResponse().setResponseCode(429).setBody("rate limited"))
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody("""{"token":"tok","me":{"username":"u1","react":{"left":1,"unlimited":false,"max":5}}}"""))
        val s = newShiroko()
        val acc = mutableMapOf<String, Any?>("username" to "u1", "password" to "p1")
        val result = s.loginAccount(acc)
        assertEquals(2, server.requestCount)
        assertEquals("tok", result["token"])
    }

    @Test
    fun refresh401ThenLogin() = runBlocking<Unit> {
        server.enqueue(MockResponse().setResponseCode(401).setBody("unauthorized"))
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody("""{"token":"tok2","me":{"username":"u1","react":{"left":1,"unlimited":false,"max":5}}}"""))
        val s = newShiroko()
        val acc = mutableMapOf<String, Any?>("username" to "u1", "password" to "p1", "token" to "old-token")
        val me = s.refresh(acc)
        assertEquals(2, server.requestCount)
        assertEquals("tok2", acc["token"])
        assertEquals("u1", (me as? Map<*, *>)?.get("username"))
    }

    @Test
    fun refreshLogin403ReturnsNull() = runBlocking<Unit> {
        server.enqueue(MockResponse().setResponseCode(403).setBody("forbidden"))
        val s = newShiroko()
        val acc = mutableMapOf<String, Any?>("username" to "u1", "password" to "p1")
        val me = s.refresh(acc)
        assertNull(me)
    }

    @Test
    fun createAccountRegistersAndTrims() = runBlocking<Unit> {
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody("""{"token":"t","me":{"username":"u","react":{"left":1,"unlimited":false,"max":5}}}"""))
        val s = newShiroko()
        val pool = mutableListOf<ShirokoAccount>()
        val acc = s.createAccount(pool)
        assertEquals(1, pool.size)
        val username = acc["username"] as? String
        assertNotNull(username)
        assertTrue(username!!.startsWith("sw"))
        assertEquals("t", acc["token"])
        val req = server.takeRequest()!!
        val body = org.json.JSONObject(req.body!!.readUtf8())
        assertEquals(username, body.getString("username"))
        assertEquals("", body.getString("cf"))
    }

    @Test
    fun parallelReactionFasterThanSequentialAndComplete() = runBlocking<Unit> {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val respBody = when (request.path) {
                    "/api/auth/register" -> """{"token":"t","me":{"username":"u","react":{"left":1,"unlimited":false,"max":5}}}"""
                    "/api/me" -> """{"username":"u","react":{"left":1,"unlimited":false,"max":5}}"""
                    "/api/react" -> """{"sent":1,"total":1,"results":[{"ok":true,"text":"done"}],"react":{"left":0,"unlimited":false,"max":5}}"""
                    else -> """{"error":"unexpected path: ${request.path}"}"""
                }
                val code = if (request.path in setOf("/api/auth/register", "/api/me", "/api/react")) 200 else 404
                return MockResponse()
                    .setResponseCode(code)
                    .setHeader("Content-Type", "application/json")
                    .setBodyDelay(200, java.util.concurrent.TimeUnit.MILLISECONDS)
                    .setBody(respBody)
            }
        }
        val targets = listOf(
            "https://wa.com/c/1/1" to "\uD83D\uDD25",
            "https://wa.com/c/1/2" to "\uD83D\uDE0A",
            "https://wa.com/c/1/3" to "\u2764")
        val s = newShiroko()
        val runner = ChannelReactionRunner(s)
        val pStart = System.currentTimeMillis()
        val parallel = runner.runParallel(targets)
        val parallelMs = System.currentTimeMillis() - pStart
        assertEquals(3, parallel.size)
        assertTrue(parallel.all { it.ok })
        assertTrue(parallel.all { it.data != null })

        // Sequential baseline on a fresh instance with a fresh pool.
        context.filesDir.resolve(".shiroko_pool.json").delete()
        val s2 = newShiroko()
        val runner2 = ChannelReactionRunner(s2)
        val seqStart = System.currentTimeMillis()
        val sequential = runner2.runSequential(targets)
        val sequentialMs = System.currentTimeMillis() - seqStart
        assertEquals(3, sequential.size)
        assertTrue(sequential.all { it.ok })
        assertTrue(sequentialMs > 500)
        assertTrue(parallelMs < sequentialMs * 0.8,
            "parallel ($parallelMs ms) should be faster than sequential ($sequentialMs ms)")
    }
}
