package com.jayra.app.data

internal object JayraEnd {
    private const val B62 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private val K = intArrayOf(0x4A, 0x79, 0x33, 0x52, 0x61, 0x2D, 0x9B, 0x5E)

    private fun d(p1: String, p2: String, p3: String, p4: String, p5: String): String {
        val s = p1 + p2 + p3 + p4 + p5
        var n = java.math.BigInteger.ZERO
        val base = java.math.BigInteger.valueOf(62L)
        for (ch in s) {
            val idx = B62.indexOf(ch)
            n = n.multiply(base).add(java.math.BigInteger.valueOf(idx.toLong()))
        }
        var raw = n.toByteArray()
        if (raw.size > 1 && raw[0] == 0.toByte()) raw = raw.copyOfRange(1, raw.size)
        val len = raw[0].toInt() and 0xFF
        val out = ByteArray(len)
        for (i in 0 until len) {
            out[i] = ((raw[i + 1].toInt() and 0xFF) xor K[i % K.size]).toByte()
        }
        return String(out, Charsets.UTF_8)
    }

    private const val __sanka = "gSVTbp"
    private const val __animekompiV10 = "OoO2"
    private const val __animekompiV11 = "9u4tJc"
    private const val __anichin = "j8Y"
    private const val __anichinSlash = "CVKv"
    private const val __komiku = "oPDcU"
    private const val __komikuSlash = "GsO"
    private const val __winbu = "ZwL7"
    private const val __winbuSlash = "fTKoY"
    private const val __nexadev = "o8By"
    private const val __nexadevGpt4 = "YKs1aqaazv"
    private const val __nexadevSpotifyPl = "ravPH9tmB"
    private const val __siputzx = "4DQ6"
    private const val __unlimitedAiChat = "dTi0EjN"
    private const val __unlimitedAiOrigin = "NSsQewg"
    private const val __unlimitedAiRef = "Y9Loaid"
    private const val __apiCloud = "uEyKpYJt"
    private const val __unggahUpload = "ptPRF8Ni"
    private const val __unggahOrigin = "aRKDd"
    private const val __unggahRef = "TEVVFpJu"
    private const val __catboxUpload = "0gOfIPT"
    private const val __litterboxUpload = "AkyyuUYKIoLkc"
    private const val __ytMusicOrigin = "efBoBCJ"
    private const val __ytMusicApi = "yLXvmprm"
    private const val __ytApi = "XGOfG1NzWn"
    private const val __ytOrigin = "wb0o"

    val sanka: String by lazy { d(AppCfgA.sanka, AppCfgB.sanka, AppCfgC.sanka, AppCfgD.sanka, __sanka) }
    val animekompiV10: String by lazy { d(AppCfgA.animekompiV10, AppCfgB.animekompiV10, AppCfgC.animekompiV10, AppCfgD.animekompiV10, __animekompiV10) }
    val animekompiV11: String by lazy { d(AppCfgA.animekompiV11, AppCfgB.animekompiV11, AppCfgC.animekompiV11, AppCfgD.animekompiV11, __animekompiV11) }
    val anichin: String by lazy { d(AppCfgA.anichin, AppCfgB.anichin, AppCfgC.anichin, AppCfgD.anichin, __anichin) }
    val anichinSlash: String by lazy { d(AppCfgA.anichinSlash, AppCfgB.anichinSlash, AppCfgC.anichinSlash, AppCfgD.anichinSlash, __anichinSlash) }
    val komiku: String by lazy { d(AppCfgA.komiku, AppCfgB.komiku, AppCfgC.komiku, AppCfgD.komiku, __komiku) }
    val komikuSlash: String by lazy { d(AppCfgA.komikuSlash, AppCfgB.komikuSlash, AppCfgC.komikuSlash, AppCfgD.komikuSlash, __komikuSlash) }
    val winbu: String by lazy { d(AppCfgA.winbu, AppCfgB.winbu, AppCfgC.winbu, AppCfgD.winbu, __winbu) }
    val winbuSlash: String by lazy { d(AppCfgA.winbuSlash, AppCfgB.winbuSlash, AppCfgC.winbuSlash, AppCfgD.winbuSlash, __winbuSlash) }
    val nexadev: String by lazy { d(AppCfgA.nexadev, AppCfgB.nexadev, AppCfgC.nexadev, AppCfgD.nexadev, __nexadev) }
    val nexadevGpt4: String by lazy { d(AppCfgA.nexadevGpt4, AppCfgB.nexadevGpt4, AppCfgC.nexadevGpt4, AppCfgD.nexadevGpt4, __nexadevGpt4) }
    val nexadevSpotifyPl: String by lazy { d(AppCfgA.nexadevSpotifyPl, AppCfgB.nexadevSpotifyPl, AppCfgC.nexadevSpotifyPl, AppCfgD.nexadevSpotifyPl, __nexadevSpotifyPl) }
    val siputzx: String by lazy { d(AppCfgA.siputzx, AppCfgB.siputzx, AppCfgC.siputzx, AppCfgD.siputzx, __siputzx) }
    val unlimitedAiChat: String by lazy { d(AppCfgA.unlimitedAiChat, AppCfgB.unlimitedAiChat, AppCfgC.unlimitedAiChat, AppCfgD.unlimitedAiChat, __unlimitedAiChat) }
    val unlimitedAiOrigin: String by lazy { d(AppCfgA.unlimitedAiOrigin, AppCfgB.unlimitedAiOrigin, AppCfgC.unlimitedAiOrigin, AppCfgD.unlimitedAiOrigin, __unlimitedAiOrigin) }
    val unlimitedAiRef: String by lazy { d(AppCfgA.unlimitedAiRef, AppCfgB.unlimitedAiRef, AppCfgC.unlimitedAiRef, AppCfgD.unlimitedAiRef, __unlimitedAiRef) }
    val apiCloud: String by lazy { d(AppCfgA.apiCloud, AppCfgB.apiCloud, AppCfgC.apiCloud, AppCfgD.apiCloud, __apiCloud) }
    val unggahUpload: String by lazy { d(AppCfgA.unggahUpload, AppCfgB.unggahUpload, AppCfgC.unggahUpload, AppCfgD.unggahUpload, __unggahUpload) }
    val unggahOrigin: String by lazy { d(AppCfgA.unggahOrigin, AppCfgB.unggahOrigin, AppCfgC.unggahOrigin, AppCfgD.unggahOrigin, __unggahOrigin) }
    val unggahRef: String by lazy { d(AppCfgA.unggahRef, AppCfgB.unggahRef, AppCfgC.unggahRef, AppCfgD.unggahRef, __unggahRef) }
    val catboxUpload: String by lazy { d(AppCfgA.catboxUpload, AppCfgB.catboxUpload, AppCfgC.catboxUpload, AppCfgD.catboxUpload, __catboxUpload) }
    val litterboxUpload: String by lazy { d(AppCfgA.litterboxUpload, AppCfgB.litterboxUpload, AppCfgC.litterboxUpload, AppCfgD.litterboxUpload, __litterboxUpload) }
    val ytMusicOrigin: String by lazy { d(AppCfgA.ytMusicOrigin, AppCfgB.ytMusicOrigin, AppCfgC.ytMusicOrigin, AppCfgD.ytMusicOrigin, __ytMusicOrigin) }
    val ytMusicApi: String by lazy { d(AppCfgA.ytMusicApi, AppCfgB.ytMusicApi, AppCfgC.ytMusicApi, AppCfgD.ytMusicApi, __ytMusicApi) }
    val ytApi: String by lazy { d(AppCfgA.ytApi, AppCfgB.ytApi, AppCfgC.ytApi, AppCfgD.ytApi, __ytApi) }
    val ytOrigin: String by lazy { d(AppCfgA.ytOrigin, AppCfgB.ytOrigin, AppCfgC.ytOrigin, AppCfgD.ytOrigin, __ytOrigin) }
}
