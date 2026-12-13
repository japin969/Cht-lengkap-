package com.jayra.app.ui.hub

enum class HubCategoryStyle {
    ANIME,
    KOMIK,
    DONGHUA,
    DONGHUB,
    WINBU,
    REACTION
}

class HubRepository {
    fun getCategories(): List<HubCategory> {
        return listOf(
            HubCategory(
                id = "anime",
                title = "Animekompi",
                countLabel = "4.000+ judul",
                thumbRes = 0,
                startColor = 0xFFF7B8CCL,
                endColor = 0xFFB8DCF2L,
                style = HubCategoryStyle.ANIME
            ),
            HubCategory(
                id = "winbu",
                title = "Winbu",
                countLabel = "5.500+ judul",
                thumbRes = 0,
                startColor = 0xFFFCD6E0L,
                endColor = 0xFFD9C7EEL,
                style = HubCategoryStyle.WINBU
            ),
            HubCategory(
                id = "komik",
                title = "Komik",
                countLabel = "2.650+ Judul",
                thumbRes = 0,
                startColor = 0xFFF4DCE4L,
                endColor = 0xFFE6D5DCL,
                style = HubCategoryStyle.KOMIK
            ),
            HubCategory(
                id = "donghua",
                title = "Donghua",
                countLabel = "3.140+ Judul",
                thumbRes = 0,
                startColor = 0xFFBED3E4L,
                endColor = 0xFFECE6DDL,
                style = HubCategoryStyle.DONGHUA
            ),
            HubCategory(
                id = "donghub",
                title = "Donghub",
                countLabel = "4.980+ Judul",
                thumbRes = 0,
                startColor = 0xFFF9EEF1L,
                endColor = 0xFFECE0E5L,
                style = HubCategoryStyle.DONGHUB
            ),
            HubCategory(
                id = "reaction_saluran",
                title = "Reaction Saluran",
                countLabel = "Kirim reaction WA",
                thumbRes = 0,
                startColor = 0xFFFBD3D7L,
                endColor = 0xFFD8F3DC,
                style = HubCategoryStyle.REACTION
            )
        )
    }
}

data class HubCategory(
    val id: String,
    val title: String,
    val countLabel: String,
    val thumbRes: Int,
    val startColor: Long,
    val endColor: Long,
    val style: HubCategoryStyle = HubCategoryStyle.ANIME
)
