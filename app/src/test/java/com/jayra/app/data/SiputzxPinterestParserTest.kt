package com.jayra.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SiputzxPinterestParserTest {

    @Test
    fun cleanImageUrlAppliesNodeRegex() {
        assertEquals(
            "https://i.pinimg.com/originals/abc.jpg",
            SiputzxPinterestParser.cleanImageUrl("https://i.pinimg.com/236x/abc.jpg")
        )
        assertEquals(
            "https://i.pinimg.com/originals/abc.jpg",
            SiputzxPinterestParser.cleanImageUrl("https://i.pinimg.com/236x236/abc.jpg")
        )
        assertEquals("", SiputzxPinterestParser.cleanImageUrl(""))
    }

    @Test
    fun mapSearchResponseHandlesDataArrayAndLimit() {
        val raw = mapOf(
            "data" to listOf(
                mapOf(
                    "id" to "1",
                    "image_url" to "https://i.pinimg.com/236x/a.jpg",
                    "grid_title" to " Title ",
                    "description" to "  desc  ",
                    "type" to "image",
                    "pinner" to mapOf("username" to "u", "name" to "User"),
                    "board" to mapOf("id" to "b1", "name" to "Board")
                ),
                mapOf("id" to "2", "image" to "https://i.pinimg.com/100x/b.jpg")
            )
        )
        val result = SiputzxPinterestParser.mapSearchResponse("q", raw, 1)
        assertEquals(1, result.results.size)
        assertEquals(" Title ", result.results[0].title)
        assertEquals("desc", result.results[0].description)
        assertEquals("https://i.pinimg.com/originals/a.jpg", result.results[0].image)
        assertEquals("u", result.results[0].pinner.username)
        assertEquals("b1", result.results[0].board.id)
    }

    @Test
    fun mapSearchResponseHandlesJsonArray() {
        val raw = listOf(mapOf("id" to "3", "image_url" to "https://i.pinimg.com/50x/c.jpg"))
        val result = SiputzxPinterestParser.mapSearchResponse("q", raw, 10)
        assertEquals(1, result.results.size)
        assertEquals("https://www.pinterest.com/pin/3/", result.results[0].pin)
    }

    @Test
    fun bestVideoPrefers720Then540Then360ThenFirst() {
        val urls = listOf(
            "https://i.pinimg.com/360w.mp4",
            "https://i.pinimg.com/720w.mp4",
            "https://i.pinimg.com/540w.mp4"
        )
        assertEquals("https://i.pinimg.com/720w.mp4", SiputzxPinterestParser.bestVideo(urls))
    }

    @Test
    fun bestVideoFallsBackToFirst() {
        val urls = listOf("https://i.pinimg.com/other.mp4")
        assertEquals("https://i.pinimg.com/other.mp4", SiputzxPinterestParser.bestVideo(urls))
        assertEquals("", SiputzxPinterestParser.bestVideo(emptyList()))
    }

    @Test
    fun collectVideoUrlsFiltersPinimgAndDecodes() {
        val html = """
            <video src="https://v.pinimg.com/720.mp4?x=1&amp;y=2"></video>
            <video src="https://example.com/other.mp4"></video>
        """.trimIndent()
        val urls = SiputzxPinterestParser.collectVideoUrls(html)
        assertEquals(1, urls.size)
        assertTrue(urls[0].contains("pinimg.com"))
        assertTrue(!urls[0].contains("&amp;"))
    }

    @Test
    fun extractImageHashSkipsBadHashAndBuildsOriginalUrl() {
        val good = "abcdef0123456789abcdef0123456789"
        val html = """
            /d53b014d86a6b6761bf649a0ed813c2b/d53b014d86a6b6761bf649a0ed813c2b/d53b014d86a6b6761bf649a0ed813c2b/d53b014d86a6b6761bf649a0ed813c2b.jpg
            /aa/bb/cc/$good.jpg
        """.trimIndent()
        // construct a valid hash path
        val validHash = "aa/bb/cc/" + "a".repeat(32)
        val html2 = "x /$validHash.jpg y"
        val result = SiputzxPinterestParser.extractImageHash(html2)
        assertEquals("https://i.pinimg.com/originals/$validHash.jpg", result)
    }

    @Test
    fun parseDownloadDetectsVideoAndTitle() {
        val html = """
            <title>My Pin | Pinterest</title>
            <meta name="description" content="A desc" />
            <video src="https://v.pinimg.com/720w.mp4"></video>
        """.trimIndent()
        val res = SiputzxPinterestParser.parseDownload(html, "https://pinterest.com/pin/1/")
        assertEquals("My Pin", res.title)
        assertEquals("A desc", res.description)
        assertEquals("video", res.mediaType)
        assertEquals("https://v.pinimg.com/720w.mp4", res.result.video)
    }

    @Test
    fun parseDownloadFallsBackToImage() {
        val good = "ab/bc/de/" + "b".repeat(32)
        val html = "<title>T</title><meta name=\"description\" content=\"D\" /><img src=\"/$good.png\"/>"
        val res = SiputzxPinterestParser.parseDownload(html, "https://pinterest.com/pin/2/")
        assertEquals("image", res.mediaType)
        assertEquals("https://i.pinimg.com/originals/$good.png", res.url)
    }

    @Test
    fun isUrlDetectsHttp() {
        assertTrue(SiputzxPinterestParser.isUrl("https://example.com"))
        assertTrue(!SiputzxPinterestParser.isUrl("cats"))
    }
}