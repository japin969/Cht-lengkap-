package com.jayra.app.ui.hub

class HubRepository {
    fun getCategories(): List<HubCategory> {
        return listOf(
            HubCategory("anime", "Anime", "4.820+ Judul", 0, 0xFFF5A8C0L, 0xFFB7D9F0L),
            HubCategory("komik", "Komik", "2.650+ Judul", 0, 0xFFF3C9D6L, 0xFFEADCE2L),
            HubCategory("donghua", "Donghua", "3.140+ Judul", 0, 0xFFB9CFE2L, 0xFFE8E3DAL),
            HubCategory("donghub", "Donghub", "4.980+ Judul", 0, 0xFFF6D7DEL, 0xFFF0E4E8L)
        )
    }
}

data class HubCategory(
    val id: String,
    val title: String,
    val countLabel: String,
    val thumbRes: Int,
    val startColor: Long,
    val endColor: Long
)
