package com.jayra.app.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.URLDecoder
import java.util.Base64

class PinterestRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var repo: PinterestRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val base = server.url("").toString().trimEnd('/')
        repo = PinterestRepository(
            baseUrl = base,
            uguuUploadUrl = "$base/upload",
            bingSearchUrl = "$base/images/search"
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun b64(text: String): String =
        Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))

    @Test
    fun cleanTrimsAndCollapsesWhitespace() {
        assertEquals("Hello World", PinterestRepository.clean("  Hello \n\t  World  "))
        assertEquals("", PinterestRepository.clean(null))
        assertEquals("123", PinterestRepository.clean(123))
    }

    @Test
    fun decodeBoardIdUsesBase64NodeId() {
        val nodeId = b64("board:9988776655")
        assertEquals("9988776655", PinterestRepository.decodeBoardId(nodeId, "fallback"))
        assertEquals("fallback", PinterestRepository.decodeBoardId("", "fallback"))
        assertEquals("fallback", PinterestRepository.decodeBoardId("!!!notbase64", "fallback"))
    }

    @Test
    fun extractPinIdHandlesDigitsUrlAndPinItRedirect() {
        assertEquals("123456789012345678", PinterestRepository.extractPinId("123456789012345678"))
        assertEquals(
            "123456789012345678",
            PinterestRepository.extractPinId("https://www.pinterest.com/pin/123456789012345678/")
        )
        assertNull(PinterestRepository.extractPinId("https://pin.it/abc123"))
        assertEquals(
            "123456789012345678",
            PinterestRepository.extractPinId(
                "https://pin.it/abc123",
                "https://www.pinterest.com/pin/123456789012345678/"
            )
        )
    }

    @Test
    fun searchScopeUsesPinsForAllAndImagesAndVideosForVideos() {
        assertEquals("pins", PinterestRepository.searchScope("all"))
        assertEquals("pins", PinterestRepository.searchScope("image"))
        assertEquals("pins", PinterestRepository.searchScope("gambar"))
        assertEquals("videos", PinterestRepository.searchScope("video"))
        assertEquals("www/search/pins.js", PinterestRepository.searchHandlerForScope("pins"))
        assertEquals("www/search/videos.js", PinterestRepository.searchHandlerForScope("videos"))
    }

    @Test
    fun ensureSessionAndSearchSendExactContractAndParseTopLevelBookmark() = runTest {
        val recorded = mutableListOf<RecordedRequest>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recorded += request
                return when {
                    request.path == "/" -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Set-Cookie", "csrftoken=csrf_abc123; Path=/")
                        .addHeader("Set-Cookie", "_pinterest_sess=sess_xyz; Path=/")
                        .setBody("<html>ok</html>")
                    request.path?.startsWith("/resource/BaseSearchResource/get/") == true -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """
                            {
                              "resource_response": {
                                "status": "success",
                                "bookmark": "bm_page_2",
                                "data": {
                                  "results": [
                                    {
                                      "id": "100100100100",
                                      "title": "Cute Cat",
                                      "images": {"orig": {"url": "https://i.pinimg.com/orig/cat.jpg", "width": 800, "height": 1000}}
                                    },
                                    {
                                      "id": "200200200200",
                                      "title": "Cat Video",
                                      "images": {"orig": {"url": "https://i.pinimg.com/orig/vid.jpg"}},
                                      "videos": {
                                        "video_list": {
                                          "V_720P": {"url": "https://v.pinimg.com/cat_720.mp4", "width": 720, "height": 1280, "duration": 9000}
                                        }
                                      }
                                    }
                                  ]
                                }
                              }
                            }
                            """.trimIndent()
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val page = repo.search(type = "all", query = "cat", limit = 10).getOrThrow()
        assertEquals("csrf_abc123", repo.currentSessionCsrf())
        assertTrue(repo.currentSessionCookie().orEmpty().contains("csrftoken=csrf_abc123"))
        assertEquals("bm_page_2", page.bookmark)
        assertEquals(2, page.items.size)
        assertEquals("image", page.items[0].mediaType)
        assertEquals("video", page.items[1].mediaType)
        assertEquals("https://v.pinimg.com/cat_720.mp4", page.items[1].downloadUrl)

        val apiReq = recorded.first { it.path?.startsWith("/resource/BaseSearchResource/get/") == true }
        val url = apiReq.requestUrl!!
        assertEquals("/resource/BaseSearchResource/get/", url.encodedPath)
        assertEquals("/search/pins/?q=cat", url.queryParameter("source_url"))
        val dataJson = URLDecoder.decode(url.queryParameter("data")!!, "UTF-8")
        assertTrue("scope must be pins: $dataJson", dataJson.contains("\"scope\":\"pins\""))
        assertTrue("bookmarks must be JSON array: $dataJson", dataJson.contains("\"bookmarks\":[]"))

        assertEquals("csrf_abc123", apiReq.getHeader("X-CSRFToken"))
        assertEquals("active", apiReq.getHeader("X-Pinterest-AppState"))
        assertEquals("www/search/pins.js", apiReq.getHeader("X-Pinterest-PWS-Handler"))
        assertEquals("XMLHttpRequest", apiReq.getHeader("X-Requested-With"))
        assertTrue(apiReq.getHeader("User-Agent")!!.contains("Chrome/131.0.0.0"))
        assertTrue(apiReq.getHeader("Cookie")!!.contains("csrftoken=csrf_abc123"))
        assertTrue(apiReq.getHeader("Referer")!!.endsWith("/search/pins/?q=cat"))

        // Video filter uses videos scope & handler
        repo.search(type = "video", query = "cat", limit = 10).getOrThrow()
        val videoReq = recorded.last()
        assertEquals("/search/videos/?q=cat", videoReq.requestUrl!!.queryParameter("source_url"))
        assertEquals("www/search/videos.js", videoReq.getHeader("X-Pinterest-PWS-Handler"))

        // Image filter uses pins scope and filters out video items
        val imagePage = repo.search(type = "image", query = "cat", limit = 10).getOrThrow()
        assertEquals(1, imagePage.items.size)
        assertEquals("100100100100", imagePage.items[0].id)
    }

    @Test
    fun resourcePropagates404AndJsonApiErrorInsteadOfSilentEmpty() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when {
                    request.path == "/" -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Set-Cookie", "csrftoken=tok; Path=/")
                    request.path?.contains("missing") == true -> MockResponse().setResponseCode(404)
                    else -> MockResponse().setResponseCode(200).setBody(
                        """{"resource_response":{"error":{"status":"failure","http_status":404,"message":"API method not found."},"data":null}}"""
                    )
                }
            }
        }

        val http404 = repo.search("all", "missing")
        assertTrue(http404.isFailure)
        val ex1 = http404.exceptionOrNull() as PinterestException
        assertEquals(404, ex1.httpCode)
        assertTrue(ex1.message!!.contains("404"))

        val json404 = repo.search("all", "badmethod")
        assertTrue(json404.isFailure)
        val ex2 = json404.exceptionOrNull() as PinterestException
        assertEquals(404, ex2.httpCode)
        assertTrue(ex2.message!!.contains("API method not found"))
    }

    @Test
    fun resolveVideoDirectUrlFollowsMasterToSubPlaylistToCmfv() {
        val base = server.url("").toString().trimEnd('/')
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.path) {
                    "/hls/master.m3u8" -> MockResponse().setBody(
                        """
                        #EXTM3U
                        #EXT-X-STREAM-INF:BANDWIDTH=500000
                        low/playlist.m3u8
                        #EXT-X-STREAM-INF:BANDWIDTH=2000000
                        high/playlist.m3u8
                        """.trimIndent()
                    )
                    "/hls/high/playlist.m3u8" -> MockResponse().setBody(
                        """
                        #EXTM3U
                        #EXT-X-MAP:URI="video_720p.cmfv"
                        #EXTINF:5.0,
                        seg0.cmfv
                        """.trimIndent()
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val direct = repo.resolveVideoDirectUrl("$base/hls/master.m3u8")
        assertEquals("$base/hls/high/video_720p.cmfv", direct)
    }

    @Test
    fun mapPinClassifiesImageGifVideoCarouselAndStoryPages() {
        val imagePin = PinterestRepository.mapPin(
            mapOf("id" to "1", "images" to mapOf("orig" to mapOf("url" to "https://i.pinimg.com/a.jpg")))
        )!!
        assertEquals("image", imagePin.mediaType)

        val gifPin = PinterestRepository.mapPin(
            mapOf("id" to "2", "images" to mapOf("orig" to mapOf("url" to "https://i.pinimg.com/anim.gif")))
        )!!
        assertEquals("gif", gifPin.mediaType)
        assertEquals("gif", gifPin.downloadFormat)

        val videoPin = PinterestRepository.mapPin(
            mapOf(
                "id" to "3",
                "videos" to mapOf(
                    "video_list" to mapOf(
                        "V_480P" to mapOf("url" to "https://v.pinimg.com/480.mp4", "width" to 480),
                        "V_720P" to mapOf("url" to "https://v.pinimg.com/720.mp4", "width" to 720),
                        "HLS" to mapOf("url" to "https://v.pinimg.com/master.m3u8", "width" to 1080)
                    )
                )
            )
        )!!
        assertEquals("video", videoPin.mediaType)
        assertEquals("https://v.pinimg.com/720.mp4", videoPin.downloadUrl)
        assertEquals("mp4", videoPin.downloadFormat)

        val carouselPin = PinterestRepository.mapPin(
            mapOf(
                "id" to "4",
                "carousel_data" to mapOf(
                    "carousel_slots" to listOf(
                        mapOf("id" to "s1", "title" to "Slide 1", "images" to mapOf("orig" to mapOf("url" to "https://i.pinimg.com/s1.jpg"))),
                        mapOf("id" to "s2", "title" to "Slide 2", "images" to mapOf("orig" to mapOf("url" to "https://i.pinimg.com/s2.jpg")))
                    )
                ),
                "story_pin_data" to mapOf(
                    "pages" to listOf(
                        mapOf("image" to mapOf("url" to "https://i.pinimg.com/p1.jpg"))
                    )
                )
            )
        )!!
        assertEquals("carousel", carouselPin.mediaType)
        assertEquals(2, carouselPin.carouselItems.size)
        assertEquals(listOf("https://i.pinimg.com/p1.jpg"), carouselPin.storyPages)
        assertEquals("https://i.pinimg.com/s1.jpg", carouselPin.image)
    }

    @Test
    fun stalkAndLensUploadWorkAgainstMockServer() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when {
                    request.path == "/" -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Set-Cookie", "csrftoken=tok_s; Path=/")
                    request.path?.startsWith("/resource/UserProfileResource/get/") == true -> MockResponse()
                        .setBody("""{"resource_response":{"status":"success","data":{"id":"u1","username":"jayra","full_name":"Jayra Official","follower_count":99}}}""")
                    request.path?.startsWith("/resource/UserPinsResource/get/") == true -> MockResponse()
                        .setBody("""{"resource_response":{"status":"success","data":{"results":[{"id":"999999999999","title":"Wall","images":{"orig":{"url":"https://i.pinimg.com/w.jpg"}}}]}}}""")
                    request.path == "/upload" -> MockResponse()
                        .setBody("""{"success":true,"files":[{"url":"https://d.uguu.se/test.jpg"}]}""")
                    request.path?.startsWith("/images/search") == true -> MockResponse()
                        .setBody("""<a class="iusc" m="{&quot;murl&quot;:&quot;https://i.pinimg.com/match.jpg&quot;,&quot;purl&quot;:&quot;https://www.pinterest.com/pin/123/&quot;,&quot;t&quot;:&quot;Match&quot;}"></a>""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val stalked = repo.stalk("@jayra").getOrThrow()
        assertEquals("jayra", stalked.user.username)
        assertEquals("Jayra Official", stalked.user.fullName)
        assertEquals(1, stalked.pins.size)

        val lensItems = repo.lens(byteArrayOf(1, 2, 3), limit = 5).getOrThrow()
        assertEquals(1, lensItems.size)
        assertEquals("https://i.pinimg.com/match.jpg", lensItems[0].imageUrl)
        assertEquals("Match", lensItems[0].title)
    }

    @Test
    fun creatorDecodeNeverThrows() {
        val result = runCatching {
            PinterestRepository.decodeCreator("abc", "def", "ghi", "0", 17)
        }.getOrNull()
        assertNotNull(result)
        assertTrue(result is String)
        assertEquals("", PinterestRepository.decodeCreator("", "", "", "", 0))
        assertFalse(PinterestRepository.fnv1a("test") == 0L)
    }
}
