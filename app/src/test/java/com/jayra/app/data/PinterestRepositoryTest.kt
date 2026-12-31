package com.jayra.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class PinterestRepositoryTest {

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
    fun extractPinIdHandlesDigitsUrlAndPinIt() {
        assertEquals("123456789012345678", PinterestRepository.extractPinId("123456789012345678"))
        assertEquals(
            "123456789012345678",
            PinterestRepository.extractPinId("https://www.pinterest.com/pin/123456789012345678/")
        )
        assertEquals(
            "123456789012345678",
            PinterestRepository.extractPinId("https://www.pinterest.com/pin/123456789012345678/?nic=1")
        )
        assertNull(PinterestRepository.extractPinId("https://pin.it/abc123"))
        assertEquals(
            "123456789012345678",
            PinterestRepository.extractPinId(
                "https://pin.it/abc123",
                "https://www.pinterest.com/pin/123456789012345678/"
            )
        )
        assertNull(PinterestRepository.extractPinId("no id here"))
    }

    @Test
    fun mapVideosSortsByWidthAndDetectsFormatAndDuration() {
        val pin = mapOf(
            "images" to mapOf("orig" to mapOf("url" to "https://i.pinimg.com/orig.jpg")),
            "videos" to mapOf(
                "video_list" to mapOf(
                    "V_720P" to mapOf(
                        "url" to "https://v.pinimg.com/720.mp4",
                        "width" to 720,
                        "height" to 1280,
                        "duration" to 12000
                    ),
                    "HLS" to mapOf(
                        "url" to "https://v.pinimg.com/master.m3u8",
                        "width" to 1080,
                        "height" to 1920,
                        "duration" to 12000
                    ),
                    "V_474P" to mapOf(
                        "url" to "https://v.pinimg.com/474.mp4",
                        "width" to 474,
                        "height" to 842,
                        "duration" to 12000
                    )
                )
            )
        )
        val videos = PinterestRepository.mapVideos(pin)
        assertEquals(3, videos.size)
        assertEquals(listOf(1080, 720, 474), videos.map { it.width })
        val hls = videos.first { it.quality == "HLS" }
        assertEquals("hls", hls.format)
        assertEquals("https://i.pinimg.com/orig.jpg", hls.thumbnail)
        val mp4 = videos.first { it.quality == "V_720P" }
        assertEquals("mp4", mp4.format)
        assertEquals(12, mp4.durationSeconds)
    }

    @Test
    fun mapPinFullFieldsAndPreferredDownload() {
        val boardNode = b64("board:445566")
        val pin = mapOf(
            "id" to "123456789012345678",
            "title" to "  Sunset   Beach ",
            "description" to "Nice   photo",
            "alt_text" to "alt",
            "link" to "https://example.com/photo",
            "domain" to "example.com",
            "created_at" to "2024-05-01",
            "reaction_counts" to mapOf("1" to 3, "heart" to 4),
            "images" to mapOf(
                "orig" to mapOf(
                    "url" to "https://i.pinimg.com/orig.jpg",
                    "width" to 1200,
                    "height" to 1600
                ),
                "736x" to mapOf("url" to "https://i.pinimg.com/736.jpg"),
                "474x" to mapOf("url" to "https://i.pinimg.com/474.jpg")
            ),
            "videos" to mapOf(
                "video_list" to mapOf(
                    "HLS" to mapOf(
                        "url" to "https://v.pinimg.com/master.m3u8",
                        "width" to 1280,
                        "height" to 720
                    ),
                    "EXP7" to mapOf(
                        "url" to "https://v.pinimg.com/exp7.mp4",
                        "width" to 720,
                        "height" to 1280
                    )
                )
            ),
            "pinner" to mapOf(
                "id" to "u1",
                "username" to "pinner",
                "full_name" to "Pin  Ner",
                "follower_count" to 42
            ),
            "board" to mapOf(
                "node_id" to boardNode,
                "name" to "My  Board",
                "pin_count" to 7
            )
        )
        val mapped = PinterestRepository.mapPin(pin)
        assertNotNull(mapped)
        mapped!!
        assertEquals("123456789012345678", mapped.id)
        assertEquals("video", mapped.type)
        assertEquals("Sunset Beach", mapped.title)
        assertEquals("Nice photo", mapped.description)
        assertEquals("alt", mapped.altText)
        assertEquals(7, mapped.reactions)
        assertEquals("https://i.pinimg.com/orig.jpg", mapped.image)
        assertEquals(1200, mapped.imageWidth)
        assertEquals(1600, mapped.imageHeight)
        assertEquals("https://i.pinimg.com/736.jpg", mapped.images["736x"])
        assertEquals("https://i.pinimg.com/474.jpg", mapped.images["474x"])
        assertEquals("https://v.pinimg.com/exp7.mp4", mapped.downloadUrl)
        assertEquals("mp4", mapped.downloadFormat)
        assertEquals("pinner", mapped.pinner?.username)
        assertEquals("Pin Ner", mapped.pinner?.fullName)
        assertEquals(42, mapped.pinner?.followers)
        assertEquals("445566", mapped.board?.id)
        assertEquals("My Board", mapped.board?.name)
        assertEquals("https://www.pinterest.com/pin/123456789012345678/", mapped.url)
    }

    @Test
    fun downloadUrlFallsBackToHlsThenImage() {
        val hlsOnly = mapOf(
            "id" to "123456789012",
            "images" to mapOf("orig" to mapOf("url" to "https://i.pinimg.com/orig.jpg")),
            "videos" to mapOf(
                "video_list" to mapOf(
                    "HLS" to mapOf("url" to "https://v.pinimg.com/master.m3u8", "width" to 720)
                )
            )
        )
        val mappedHls = PinterestRepository.mapPin(hlsOnly)!!
        assertEquals("https://v.pinimg.com/master.m3u8", mappedHls.downloadUrl)
        assertEquals("hls", mappedHls.downloadFormat)

        val imageOnly = mapOf(
            "id" to "123456789012",
            "images" to mapOf("474x" to mapOf("url" to "https://i.pinimg.com/474.jpg"))
        )
        val mappedImage = PinterestRepository.mapPin(imageOnly)!!
        assertEquals("image", mappedImage.type)
        assertEquals("https://i.pinimg.com/474.jpg", mappedImage.image)
        assertEquals("https://i.pinimg.com/474.jpg", mappedImage.downloadUrl)
        assertEquals("image", mappedImage.downloadFormat)
    }

    @Test
    fun mapSearchResponseHandlesEndBookmarkAndPins() {
        val response = mapOf(
            "results" to listOf(
                mapOf(
                    "id" to "123456789012",
                    "title" to "A",
                    "images" to mapOf("orig" to mapOf("url" to "https://i.pinimg.com/a.jpg"))
                ),
                mapOf("type" to "story")
            ),
            "bookmark" to "-end-xyz"
        )
        val page = PinterestRepository.mapSearchResponse(response)
        assertEquals(2, page.items.size) // mapPin accepts a bare map without id too; empty fields are harmless
        assertEquals("", page.bookmark)

        val next = PinterestRepository.mapSearchResponse(mapOf("results" to emptyList<Any>(), "bookmark" to "abc"))
        assertTrue(next.items.isEmpty())
        assertEquals("abc", next.bookmark)
    }

    @Test
    fun searchScopeMapsTypes() {
        assertEquals("all", PinterestRepository.searchScope("all"))
        assertEquals("images", PinterestRepository.searchScope("image"))
        assertEquals("videos", PinterestRepository.searchScope("video"))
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
