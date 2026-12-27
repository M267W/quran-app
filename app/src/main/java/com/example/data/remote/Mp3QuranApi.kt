package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class RecitersResponse(
    @Json(name = "reciters") val reciters: List<ReciterDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ReciterDto(
    @Json(name = "id") val id: Int,
    @Json(name = "name") val name: String,
    @Json(name = "letter") val letter: String? = null,
    @Json(name = "moshaf") val moshaf: List<MoshafDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class MoshafDto(
    @Json(name = "id") val id: Int,
    @Json(name = "name") val name: String,
    @Json(name = "server") val server: String,
    @Json(name = "surah_total") val surahTotal: Int = 0,
    @Json(name = "moshaf_type") val moshafType: Int? = null,
    @Json(name = "surah_list") val surahList: String = ""
)

@JsonClass(generateAdapter = true)
data class SuwarResponse(
    @Json(name = "suwar") val suwar: List<SurahDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SurahDto(
    @Json(name = "id") val id: Int,
    @Json(name = "name") val name: String,
    @Json(name = "start_page") val startPage: Int? = null,
    @Json(name = "end_page") val endPage: Int? = null,
    @Json(name = "makkia") val makkia: Int? = null
)

interface Mp3QuranApi {
    @GET("reciters")
    suspend fun getReciters(@Query("language") language: String): RecitersResponse

    @GET("suwar")
    suspend fun getSuwar(@Query("language") language: String): SuwarResponse

    companion object {
        const val BASE_URL = "https://mp3quran.net/api/v3/"
    }
}
