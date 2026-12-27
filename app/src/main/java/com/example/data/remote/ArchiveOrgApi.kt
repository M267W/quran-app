package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Path

@JsonClass(generateAdapter = true)
data class ArchiveMetadataResponse(
    @Json(name = "files") val files: List<ArchiveFileDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ArchiveFileDto(
    @Json(name = "name") val name: String,
    @Json(name = "source") val source: String? = null,
    @Json(name = "format") val format: String? = null,
    @Json(name = "size") val size: String? = null
)

interface ArchiveOrgApi {
    @GET("metadata/{itemId}")
    suspend fun getItemMetadata(@Path("itemId") itemId: String): ArchiveMetadataResponse

    companion object {
        const val BASE_URL = "https://archive.org/"
        const val ALAA_AQEL_ITEM_ID = "20230912_20230912_0800"
        const val ALAA_AQEL_DOWNLOAD_BASE = "https://archive.org/download/$ALAA_AQEL_ITEM_ID/"
        const val ALAA_AQEL_RECITER_ID = 900001
        const val ALAA_AQEL_MOSHAF_ID = 900002

        const val MAHER_ITEM_ID = "Maher_AL_Muaiqly"
        const val MAHER_DOWNLOAD_BASE = "https://archive.org/download/$MAHER_ITEM_ID/"
        const val MAHER_RECITER_ID = 900002
        const val MAHER_MOSHAF_ID = 900003
        const val MP3QURAN_MAHER_OLD_RECITER_ID = 102
    }
}
