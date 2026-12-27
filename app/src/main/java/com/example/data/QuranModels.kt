package com.example.data

import com.example.ui.i18n.AppLanguage
import java.text.Collator
import java.util.Locale

data class SurahInfo(
    val id: Int,
    val name: String,
    val startPage: Int,
    val endPage: Int,
    val makkia: Boolean
)

data class MoshafItem(
    val id: Int,
    val reciterId: Int,
    val name: String,
    val server: String,
    val surahTotal: Int,
    val surahIds: List<Int>, // Single surahs 1..114 (plus custom 1001+ for multi-surah tracks)
    val customUrls: Map<Int, String> = emptyMap(),
    val fileSizes: Map<Int, Long> = emptyMap(),
    val displayTitles: Map<Int, String> = emptyMap(),
    val multiSurahIds: Set<Int> = emptySet()
) {
    fun buildAudioUrl(surahId: Int): String =
        customUrls[surahId] ?: QuranUrlBuilder.buildSurahUrl(server, surahId)
}

data class ReciterItem(
    val id: Int,
    val name: String,
    val letter: String,
    val moshafs: List<MoshafItem>,
    val isFavorite: Boolean
)

data class PlayableTrack(
    val key: String, // "$reciterId-$moshafId-$surahId"
    val reciterId: Int,
    val reciterName: String,
    val moshafId: Int,
    val moshafName: String,
    val surahId: Int,
    val surahName: String,
    val remoteUrl: String,
    val localUri: String? = null
) {
    val isOfflineAvailable: Boolean get() = !localUri.isNullOrBlank()
    val playbackUri: String get() = localUri ?: remoteUrl
}

object QuranUrlBuilder {
    fun downloadKey(reciterId: Int, moshafId: Int, surahId: Int): String =
        "$reciterId-$moshafId-$surahId"

    fun normalizeServer(server: String): String {
        val trimmed = server.trim()
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    fun buildSurahUrl(server: String, surahId: Int): String {
        val base = normalizeServer(server)
        val padded = surahId.toString().padStart(3, '0')
        return "$base$padded.mp3"
    }

    fun encodeUrlPathSegment(fileName: String): String =
        java.net.URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")

    fun parseSurahNumberFromFileName(fileName: String): Int? {
        val clean = fileName.substringAfterLast('/').trim()
        val match = Regex("^(\\d{1,3})\\.mp3$", RegexOption.IGNORE_CASE).matchEntire(clean)
            ?: return null
        val number = match.groupValues[1].toIntOrNull() ?: return null
        return number.takeIf { it in 1..114 }
    }

    fun parseLeadingThreeDigitSurah(fileName: String): Int? {
        val clean = fileName.substringAfterLast('/').trim()
        if (!clean.endsWith(".mp3", ignoreCase = true)) return null
        val match = Regex("^(\\d{3})").find(clean) ?: return null
        val number = match.groupValues[1].toIntOrNull() ?: return null
        return number.takeIf { it in 1..114 }
    }

    fun parseSurahList(csv: String): List<Int> =
        csv.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..114 }
            .distinct()
            .sorted()

    fun parseTrackList(csv: String): List<Int> =
        csv.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it > 0 }
            .distinct()
            .sorted()

    fun sanitizeFileName(name: String): String {
        return name
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifEmpty { "quran" }
            .take(80)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
        }
    }

    fun formatDuration(ms: Long): String {
        if (ms <= 0L) return "00:00"
        val totalSeconds = ms / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun sortRecitersAlphabetically(items: List<ReciterItem>, language: AppLanguage): List<ReciterItem> {
        val locale = when (language) {
            AppLanguage.ARABIC -> Locale("ar")
            AppLanguage.FRENCH -> Locale.FRENCH
            AppLanguage.ENGLISH -> Locale.ENGLISH
        }
        val collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
        return items.sortedWith { a, b ->
            collator.compare(normalizeForSort(a.name), normalizeForSort(b.name))
        }
    }

    private fun normalizeForSort(raw: String): String {
        return raw.trim()
            .replace("أ", "ا")
            .replace("إ", "ا")
            .replace("آ", "ا")
            .replace("ٱ", "ا")
            .replace("ى", "ي")
            .replace("ة", "ه")
            .replace(Regex("[\u064B-\u065F\u0670]"), "") // strip diacritics for sorting
    }

    fun sortMoshafsByHighestQuality(items: List<MoshafItem>): List<MoshafItem> {
        return items.sortedWith(
            compareByDescending<MoshafItem> { m ->
                val text = "${m.name} ${m.server}".lowercase(Locale.ROOT)
                val bitrate = Regex("(\\d{2,3})\\s*(?:k|kbps)?").findAll(text)
                    .mapNotNull { it.groupValues[1].toIntOrNull() }
                    .filter { it in listOf(32, 48, 64, 96, 128, 160, 192, 256, 320) }
                    .maxOrNull() ?: 0
                val keywordScore = when {
                    text.contains("320") || text.contains("lossless") || text.contains("flac") -> 400
                    text.contains("عالي") || text.contains("أصل") || text.contains("hq") || text.contains("hd") || text.contains("high") -> 200
                    text.contains("متوسط") || text.contains("medium") -> 100
                    text.contains("منخفض") || text.contains("low") -> -100
                    else -> 0
                }
                bitrate + keywordScore
            }
        )
    }

    fun normalizeForSearch(raw: String): String = normalizeForSort(raw).lowercase(Locale.ROOT)
}
