package com.jayra.app.ui.emoji

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jayra.app.ui.ios.IosBottomSheet
import com.jayra.app.ui.ios.IosColors
import com.jayra.app.ui.ios.IosGlyph
import com.jayra.app.ui.ios.IosGlyphIcon
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosSfPro
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.theme.iosBounceClickable
import com.jayra.app.ui.theme.AppleEmojiFont
import com.jayra.app.util.EmojiParser

/**
 * Renders text with the bundled Apple-style color emoji font for emoji
 * clusters and SF Pro for regular text. No system emoji font is used.
 */
@Composable
fun IosEmojiText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = IosColors.label,
    fontSize: TextUnit = 22.sp,
    fontWeight: FontWeight = FontWeight.Normal,
    maxLines: Int = Int.MAX_VALUE,
    textAlign: TextAlign = TextAlign.Unspecified
) {
    BasicText(
        text = EmojiParser.parse(text),
        modifier = modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            fontFamily = IosSfPro,
            fontSize = fontSize,
            fontWeight = fontWeight,
            color = color,
            textAlign = textAlign
        )
    )
}

/** Single emoji rendered from the bundled Apple-style font, crisp at any size. */
@Composable
fun IosEmojiGlyph(
    emoji: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 24.sp,
    color: Color = Color.Unspecified
) {
    BasicText(
        text = EmojiParser.parse(emoji),
        modifier = modifier,
        maxLines = 1,
        style = TextStyle(
            fontFamily = AppleEmojiFont,
            fontSize = fontSize,
            color = color
        )
    )
}

data class EmojiCategory(
    val id: String,
    val label: String,
    val emojis: List<String>
)

object EmojiCatalog {

    private fun buildKeywords(): Map<String, String> = mapOf(
        "😀" to "senyum grin happy senang",
        "😃" to "senyum senang happy",
        "😄" to "senyum tertawa happy",
        "😁" to "grin gigi happy",
        "😆" to "tertawa ngakak laugh",
        "😅" to "keringat gugup laugh",
        "🤣" to "ngakak roll laugh",
        "😂" to "nangis ketawa laugh",
        "🙂" to "senyum smile",
        "😉" to "kedip wink",
        "😊" to "malu senyum blush",
        "😇" to "malaikat polos angel",
        "🥰" to "sayang cinta love",
        "😍" to "cinta mata hati love",
        "🤩" to "bintang kagum star",
        "😘" to "cium kiss",
        "😗" to "cium kiss",
        "😋" to "enak lidah nyam nyam",
        "😛" to "lidah tongue",
        "😜" to "lidah nakal wink",
        "🤪" to "gila lucu silly",
        "😝" to "lidah mata",
        "🤑" to "uang kaya money",
        "🤗" to "peluk hug",
        "🤭" to "tutup mulut oops",
        "🤫" to "diam shh",
        "🤔" to "pikir thinking",
        "🤐" to "tutup mulut zip",
        "🤨" to "heran alis eyebrow",
        "😐" to "netral datar neutral",
        "😑" to "datar expressionless",
        "😶" to "tanpa mulut",
        "😏" to "nyengir smirk",
        "😒" to "kesal unamused",
        "🙄" to "mata malas eye roll",
        "😬" to "grimace cringe",
        "🤥" to "bohong liar",
        "😌" to "lega relieved",
        "😔" to "sedih pensive",
        "😪" to "ngantuk sleepy",
        "🤤" to "ngiler drool",
        "😴" to "tidur sleep",
        "😷" to "masker sakit",
        "🤒" to "demam sakit",
        "🤕" to "perban sakit",
        "🤢" to "mual muntah",
        "🤮" to "muntah vomit",
        "🤧" to "bersin sakit",
        "🥵" to "panas hot",
        "🥶" to "dingin cold",
        "😵" to "pusing dizzy",
        "🤯" to "meledak kaget mind blown",
        "🤠" to "cowboy topi",
        "🥳" to "pesta party",
        "😎" to "keren kacamata cool",
        "🤓" to "kutu buku nerd",
        "🧐" to "monokel periksa",
        "😕" to "bingung confused",
        "😟" to "khawatir worried",
        "🙁" to "sedih frown",
        "😮" to "kaget oh",
        "😯" to "terkejut hush",
        "😲" to "kaget astonished",
        "😳" to "malu blush",
        "🥺" to "mohon puppy eyes",
        "😦" to "terkejut frown",
        "😨" to "takut fear",
        "😰" to "cemas anxious",
        "😥" to "sedih keringat",
        "😢" to "menangis cry",
        "😭" to "menangis keras sob",
        "😱" to "teriak takut scream",
        "😖" to "frustrasi",
        "😣" to "menderita",
        "😞" to "kecewa disappointed",
        "😓" to "keringat downcast",
        "😩" to "lelah wearied",
        "😫" to "lelah tired",
        "🥱" to "menguap yawn",
        "😤" to "kesal huff",
        "😡" to "marah angry",
        "😠" to "marah angry",
        "🤬" to "umpat marah",
        "😈" to "jahat devil",
        "👿" to "jahat devil",
        "💀" to "tengkorak mati skull",
        "💩" to "kotor poop",
        "🤡" to "badut clown",
        "👻" to "hantu ghost",
        "👽" to "alien",
        "🤖" to "robot",
        "❤️" to "cinta hati love",
        "🧡" to "cinta oranye hati",
        "💛" to "cinta kuning hati",
        "💚" to "cinta hijau hati",
        "💙" to "cinta biru hati",
        "💜" to "cinta ungu hati",
        "🖤" to "cinta hitam hati",
        "🤍" to "cinta putih hati",
        "🤎" to "cinta coklat hati",
        "💔" to "patah hati broken",
        "💕" to "dua hati love",
        "💞" to "hati berputar",
        "💓" to "detak hati",
        "💗" to "hati tumbuh",
        "💖" to "hati bersinar",
        "💘" to "panah cinta",
        "💝" to "kado hati",
        "💯" to "seratus 100",
        "🔥" to "api keren fire",
        "✨" to "kilau sparkle",
        "👍" to "jempol bagus like",
        "👎" to "jempol buruk dislike",
        "👏" to "tepuk tangan clap",
        "🙏" to "doa minta tolong thanks",
        "🤝" to "jabat tangan deal",
        "💪" to "otot kuat flex",
        "👌" to "oke ok",
        "✌️" to "damai victory",
        "🤞" to "semoga luck",
        "👀" to "mata lihat eyes",
        "🎉" to "pesta confetti",
        "🎊" to "pesta confetti ball",
        "🎁" to "kado hadiah gift",
        "🏆" to "trofi juara trophy",
        "⚽" to "bola sepak soccer",
        "🏀" to "bola basket",
        "🎮" to "game kontrol",
        "🎵" to "musik nada",
        "🎶" to "musik nada",
        "📱" to "hp ponsel phone",
        "💻" to "laptop komputer",
        "📷" to "kamera foto",
        "📞" to "telepon phone",
        "⏰" to "alarm jam",
        "⏳" to "jam pasir waktu",
        "🎂" to "kue ulang tahun cake",
        "☕" to "kopi minum",
        "🍕" to "pizza",
        "🍔" to "burger",
        "🍜" to "mie ramen",
        "🍚" to "nasi",
        "🍰" to "kue cake",
        "🍫" to "coklat",
        "🍿" to "popcorn",
        "🐱" to "kucing cat",
        "🐶" to "anjing dog",
        "🦊" to "rubah fox",
        "🐼" to "panda",
        "🦁" to "singa lion",
        "🐯" to "harimau tiger",
        "🐸" to "katak frog",
        "🐵" to "monyet monkey",
        "🌸" to "bunga sakura flower",
        "🌹" to "bunga mawar rose",
        "🌻" to "bunga matahari",
        "🌈" to "pelangi rainbow",
        "⭐" to "bintang star",
        "🌙" to "bulan malam moon",
        "☀️" to "matahari sun",
        "☁️" to "awan cloud",
        "🌧️" to "hujan rain",
        "❄️" to "salju snow",
        "⚡" to "petir listrik",
        "💧" to "air tetes",
        "🌊" to "ombak laut",
        "🚗" to "mobil car",
        "✈️" to "pesawat plane",
        "🚀" to "roket rocket",
        "🏠" to "rumah home",
        "❤" to "cinta hati love",
        "😺" to "kucing senyum",
        "🙈" to "monyet tutup mata",
        "🙉" to "monyet tutup telinga",
        "🙊" to "monyet tutup mulut",
        "💌" to "surat cinta",
        "💋" to "ciuman bibir",
        "👋" to "lambai halo hi",
        "🤚" to "tangan",
        "✋" to "tangan stop",
        "🖐️" to "tangan lima",
        "🫶" to "tangan hati love",
        "👊" to "tinju",
        "✊" to "tinju",
        "🤛" to "tinju kiri",
        "🤜" to "tinju kanan",
        "👐" to "tangan terbuka",
        "🙌" to "tangan angkat hore",
        "👐" to "tangan",
        "🤲" to "tangan doa",
        "🤝" to "jabat tangan",
        "💅" to "kuku manicure",
        "💃" to "menari dance",
        "🕺" to "menari dance",
        "🧠" to "otak brain",
        "👑" to "mahkota crown",
        "💎" to "berlian diamond",
        "🔒" to "gembok kunci lock",
        "🔑" to "kunci key",
        "🔔" to "lonceng bell",
        "🔕" to "bisukan mute",
        "📌" to "pin sematan",
        "📎" to "klip kertas",
        "✏️" to "pensil edit",
        "📝" to "catatan note",
        "✅" to "centang benar check",
        "❌" to "silang salah cross",
        "⚠️" to "peringatan warning",
        "❓" to "tanya question",
        "❗" to "seru exclamation",
        "💤" to "tidur zzz",
        "🎯" to "target",
        "🎨" to "seni palet",
        "🎤" to "mikrofon",
        "🎧" to "headphone",
        "📚" to "buku",
        "🕐" to "jam waktu",
        "🇮🇩" to "indonesia bendera",
        "🇺🇸" to "amerika bendera",
        "🇯🇵" to "jepang bendera",
        "🇰🇷" to "korea bendera",
        "🇬🇧" to "inggris bendera",
        "🇸🇬" to "singapura bendera",
        "🇲🇾" to "malaysia bendera"
    )

    val keywords: Map<String, String> by lazy { buildKeywords() }

    val categories: List<EmojiCategory> = listOf(
        EmojiCategory(
            id = "smileys",
            label = "Senyum",
            emojis = listOf(
                "😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😂", "🙂", "😉", "😊", "😇",
                "🥰", "😍", "🤩", "😘", "😗", "😋", "😛", "😜", "🤪", "😝", "🤑", "🤗",
                "🤭", "🤫", "🤔", "🤐", "🤨", "😐", "😑", "😶", "😏", "😒", "🙄", "😬",
                "🤥", "😌", "😔", "😪", "🤤", "😴", "😷", "🤒", "🤕", "🤢", "🤮", "🤧",
                "🥵", "🥶", "😵", "🤯", "🤠", "🥳", "😎", "🤓", "🧐", "😕", "😟", "🙁",
                "😮", "😯", "😲", "😳", "🥺", "😦", "😨", "😰", "😥", "😢", "😭", "😱",
                "😖", "😣", "😞", "😓", "😩", "😫", "🥱", "😤", "😡", "😠", "🤬", "😈",
                "👿", "💀", "💩", "🤡", "👻", "👽", "🤖"
            )
        ),
        EmojiCategory(
            id = "people",
            label = "Orang",
            emojis = listOf(
                "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "🤎", "💔", "💕", "💞",
                "💓", "💗", "💖", "💘", "💝", "💯", "🔥", "✨", "👍", "👎", "👏", "🙏",
                "🤝", "💪", "👌", "✌️", "🤞", "👀", "👋", "🤚", "✋", "🖐️", "🫶", "👊",
                "✊", "🤛", "🤜", "👐", "🙌", "🤲", "💅", "💃", "🕺", "🧠", "👑", "💎",
                "👶", "🧒", "👦", "👧", "🧑", "👨", "👩", "🧓", "👴", "👵", "🙈", "🙉", "🙊"
            )
        ),
        EmojiCategory(
            id = "animals",
            label = "Hewan",
            emojis = listOf(
                "🐶", "🐱", "🐭", "🐹", "🐰", "🦊", "🐻", "🐼", "🐨", "🐯", "🦁", "🐮",
                "🐷", "🐸", "🐵", "🙈", "🐔", "🐧", "🐦", "🐤", "🦆", "🦅", "🦉", "🦇",
                "🐺", "🐗", "🐴", "🦄", "🐝", "🐛", "🦋", "🐌", "🐞", "🐢", "🐍", "🐙",
                "🦑", "🦀", "🐠", "🐟", "🐡", "🐬", "🐳", "🐋", "🦈", "🌸", "🌹", "🌻",
                "🌷", "🌼", "🌿", "🍀", "🌵", "🌲", "🌳", "🍁", "🍂", "🌈", "⭐", "🌙",
                "☀️", "☁️", "🌧️", "❄️", "⚡", "💧", "🌊", "🌍"
            )
        ),
        EmojiCategory(
            id = "food",
            label = "Makanan",
            emojis = listOf(
                "🍏", "🍎", "🍐", "🍊", "🍋", "🍌", "🍉", "🍇", "🍓", "🫐", "🍈", "🍒",
                "🍑", "🥭", "🍍", "🥥", "🥝", "🍅", "🥑", "🥦", "🥬", "🥒", "🌽", "🥕",
                "🧄", "🧅", "🥔", "🍠", "🥐", "🍞", "🥖", "🧀", "🥚", "🍳", "🧇", "🥞",
                "🍔", "🍟", "🍕", "🌭", "🥪", "🌮", "🌯", "🥗", "🍝", "🍜", "🍲", "🍛",
                "🍣", "🍱", "🍤", "🍙", "🍚", "🍘", "🍥", "🥟", "🍦", "🍧", "🍨", "🍩",
                "🍪", "🎂", "🍰", "🧁", "🍫", "🍬", "🍭", "🍮", "🍯", "☕", "🍵", "🍺"
            )
        ),
        EmojiCategory(
            id = "activity",
            label = "Aktivitas",
            emojis = listOf(
                "🎉", "🎊", "🎁", "🏆", "🥇", "🥈", "🥉", "⚽", "🏀", "🏈", "⚾", "🎾",
                "🏐", "🏉", "🎱", "🏓", "🏸", "🥊", "🎯", "🎮", "🎲", "🧩", "🎨", "🎤",
                "🎧", "🎵", "🎶", "🎸", "🥁", "🎹", "🎺", "🎬", "📷", "📸", "🎭", "🎪"
            )
        ),
        EmojiCategory(
            id = "travel",
            label = "Perjalanan",
            emojis = listOf(
                "🚗", "🚕", "🚙", "🚌", "🚎", "🏎️", "🚓", "🚑", "🚒", "🚐", "🚚", "🚛",
                "🚜", "🛵", "🏍️", "🚲", "✈️", "🚀", "🚁", "⛵", "🚢", "🏠", "🏡", "🏢",
                "🏥", "🏦", "🏨", "🏫", "⛪", "🕌", "🗼", "🗽", "🏰", "⛺", "🌋", "🏖️",
                "🏝️", "🗺️", "🧭", "🌉", "🌆", "🌃", "🌌", "📍"
            )
        ),
        EmojiCategory(
            id = "objects",
            label = "Objek",
            emojis = listOf(
                "📱", "💻", "⌨️", "🖥️", "🖨️", "📞", "☎️", "📠", "📺", "📻", "⏰", "⏳",
                "⌚", "💡", "🔦", "🔒", "🔓", "🔑", "🔔", "🔕", "📌", "📎", "✏️", "📝",
                "📚", "📖", "📰", "🗞️", "📦", "✉️", "📩", "📨", "💌", "💋", "🧸", "🛒",
                "💰", "💳", "💎", "⚖️", "🔧", "🔨", "🛠️", "🧪", "🔬", "🧬", "🩺", "💊"
            )
        ),
        EmojiCategory(
            id = "symbols",
            label = "Simbol",
            emojis = listOf(
                "✅", "❌", "❎", "✔️", "✖️", "➕", "➖", "➗", "✳️", "✴️", "❇️", "‼️",
                "⁉️", "❓", "❔", "❕", "❗", "⚠️", "🚫", "⭕", "💢", "♻️", "🔰", "🔱",
                "📛", "🔟", "🔠", "🔡", "🔢", "🔣", "🔤", "🅰️", "🆎", "🅱️", "🆑", "🆒",
                "🆓", "🆔", "🆕", "🆖", "🅾️", "🆗", "🅿️", "🆘", "🆙", "🆚", "🈁", "🈲",
                "💤", "💬", "💭", "🗯️", "🕐", "🕑", "🕒", "🕓", "🕔", "🕕", "🕖", "🕗"
            )
        ),
        EmojiCategory(
            id = "flags",
            label = "Bendera",
            emojis = listOf(
                "🇮🇩", "🇺🇸", "🇬🇧", "🇯🇵", "🇰🇷", "🇸🇬", "🇲🇾", "🇹🇭", "🇻🇳", "🇵🇭",
                "🇨🇳", "🇮🇳", "🇦🇺", "🇨🇦", "🇩🇪", "🇫🇷", "🇮🇹", "🇪🇸", "🇧🇷", "🇲🇽",
                "🇷🇺", "🇸🇦", "🇦🇪", "🇹🇷", "🇳🇱", "🇸🇪", "🇨🇭", "🇵🇹", "🇬🇷", "🇵🇱"
            )
        )
    )

    val allEmojis: List<String> by lazy {
        val seen = LinkedHashSet<String>()
        categories.forEach { seen.addAll(it.emojis) }
        seen.toList()
    }

    fun search(query: String): List<String> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return allEmojis.filter { emoji ->
            if (emoji.contains(q)) return@filter true
            val kw = keywords[emoji] ?: return@filter false
            kw.split(' ').any { it.startsWith(q) || it.contains(q) }
        }
    }
}

/** Persisted recent + frequently-used emoji statistics. */
object EmojiUsageStore {
    private const val PREFS = "jayra_emoji_usage"
    private const val KEY_RECENT = "recent"
    private const val KEY_COUNTS = "counts"
    private const val MAX_RECENT = 24

    private fun prefs(context: Context): SharedPreferences? =
        runCatching { context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull()

    fun recent(context: Context): List<String> {
        val raw = prefs(context)?.getString(KEY_RECENT, "") ?: ""
        return raw.split('\u001F').map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun frequent(context: Context): List<String> {
        val raw = prefs(context)?.getString(KEY_COUNTS, "") ?: ""
        return raw.split('\n').mapNotNull { line ->
            val idx = line.lastIndexOf('\u001F')
            if (idx <= 0) return@mapNotNull null
            val emoji = line.substring(0, idx)
            val count = line.substring(idx + 1).toIntOrNull() ?: 0
            if (emoji.isBlank() || count <= 0) null else emoji to count
        }.sortedByDescending { it.second }.map { it.first }
    }

    fun record(context: Context, emoji: String) {
        val p = prefs(context) ?: return
        val cleanEmoji = emoji.trim()
        if (cleanEmoji.isEmpty()) return
        val recentList = (listOf(cleanEmoji) + recent(context).filter { it != cleanEmoji }).take(MAX_RECENT)
        val counts = frequent(context).associateWith { 1 }.toMutableMap()
        val previous = prefs(context)?.getString(KEY_COUNTS, "") ?: ""
        previous.split('\n').forEach { line ->
            val idx = line.lastIndexOf('\u001F')
            if (idx > 0) {
                val key = line.substring(0, idx)
                val n = line.substring(idx + 1).toIntOrNull() ?: 0
                if (key.isNotBlank() && n > 0) counts[key] = n
            }
        }
        counts[cleanEmoji] = (counts[cleanEmoji] ?: 0) + 1
        val encodedCounts = counts.entries.sortedByDescending { it.value }.take(64)
            .joinToString("\n") { "${it.key}\u001F${it.value}" }
        p.edit()
            .putString(KEY_RECENT, recentList.joinToString("\u001F"))
            .putString(KEY_COUNTS, encodedCounts)
            .apply()
    }
}

/**
 * Full iOS/Telegram-style emoji picker:
 * search, category tabs, Recent, Frequently used, and a full grid.
 * Every emoji is rendered with the bundled Apple-style emoji font.
 */
@Composable
fun IosEmojiPicker(
    isDark: Boolean,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    title: String = "Pilih Reaksi"
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var selectedTab by remember { mutableStateOf("recent") }
    var recentEmojis by remember { mutableStateOf(EmojiUsageStore.recent(context)) }
    var frequentEmojis by remember { mutableStateOf(EmojiUsageStore.frequent(context)) }

    val cardBg = if (isDark) Color(0xFF1C1C1E) else Color(0xFFF9F9FB)
    val cardBorder = if (isDark) Color(0xFF3A3A3C) else Color(0xFFC6C6C8)
    val fieldBg = if (isDark) Color(0xFF2C2C2E) else Color(0xFFE9E9EE)
    val labelColor = if (isDark) Color.White else Color.Black
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    val accent = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)

    val tabs = buildList {
        add("recent" to "Terbaru")
        add("frequent" to "Sering")
        EmojiCatalog.categories.forEach { add(it.id to it.label) }
    }
    val activeEmojis: List<String> = when {
        query.isNotBlank() -> EmojiCatalog.search(query)
        selectedTab == "recent" -> if (recentEmojis.isNotEmpty()) recentEmojis else EmojiCatalog.categories.first().emojis.take(32)
        selectedTab == "frequent" -> if (frequentEmojis.isNotEmpty()) frequentEmojis else EmojiCatalog.categories.first().emojis.take(32)
        else -> EmojiCatalog.categories.firstOrNull { it.id == selectedTab }?.emojis ?: EmojiCatalog.allEmojis
    }

    IosBottomSheet(visible = true, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(top = 2.dp, bottom = 14.dp)
        ) {
            BasicText(
                text = title,
                style = TextStyle(
                    fontFamily = IosSfPro,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = labelColor
                ),
                modifier = Modifier.padding(start = 6.dp, bottom = 10.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(fieldBg)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IosIcon(
                    imageVector = IosSymbols.Search,
                    contentDescription = "Cari emoji",
                    tint = secondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        BasicText(
                            text = "Cari emoji",
                            style = TextStyle(fontFamily = IosSfPro, fontSize = 15.sp, color = secondary)
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        cursorBrush = SolidColor(accent),
                        textStyle = TextStyle(fontFamily = IosSfPro, fontSize = 15.sp, color = labelColor),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f))
                            .clickable { query = "" },
                        contentAlignment = Alignment.Center
                    ) {
                        IosGlyphIcon(
                            glyph = IosGlyph.CLOSE,
                            tint = secondary,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tabs.forEach { (id, label) ->
                    val selected = query.isBlank() && selectedTab == id
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) accent else fieldBg)
                            .clickable {
                                if (query.isNotBlank()) query = ""
                                selectedTab = id
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        BasicText(
                            text = label,
                            style = TextStyle(
                                fontFamily = IosSfPro,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) Color.White else secondary
                            )
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            if (activeEmojis.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(
                        text = "Tidak ada emoji",
                        style = TextStyle(fontFamily = IosSfPro, fontSize = 14.sp, color = secondary)
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(8),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(cardBg)
                        .border(0.5.dp, cardBorder, RoundedCornerShape(14.dp)),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)
                ) {
                    items(activeEmojis) { emoji ->
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    EmojiUsageStore.record(context, emoji)
                                    recentEmojis = EmojiUsageStore.recent(context)
                                    frequentEmojis = EmojiUsageStore.frequent(context)
                                    onPick(emoji)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            IosEmojiGlyph(emoji = emoji, fontSize = 26.sp)
                        }
                    }
                }
            }
        }
    }
}
