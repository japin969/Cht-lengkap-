package com.jayra.app.ui.hub

enum class HubCategoryStyle {
    ANIME,
    KOMIK,
    DONGHUA,
    DONGHUB
}

class HubRepository {
    fun getCategories(): List<HubCategory> {
        return listOf(
            HubCategory(
                id = "anime",
                title = "Anime",
                countLabel = "4.820+ Judul",
                thumbRes = 0,
                startColor = 0xFFF7B8CCL,
                endColor = 0xFFB8DCF2L,
                style = HubCategoryStyle.ANIME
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
