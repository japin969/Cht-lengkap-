package com.jayra.app.data

object BloggerStreamExtractor {

    fun isBloggerUrl(url: String?): Boolean =
        JayraStreamExtractor.isBloggerUrl(url)

    fun isDirectVideoUrl(url: String?): Boolean =
        JayraStreamExtractor.isDirectVideoUrl(url)

    fun resolveMirrorToDirectStreams(mirror: AnimeMirrorRaw): List<AnimeStreamServer> =
        JayraStreamExtractor.resolveMirrorToDirectStreams(mirror)

    fun extract(bloggerUrl: String): List<AnimeStreamServer> =
        JayraStreamExtractor.extractBlogger(bloggerUrl)
}
