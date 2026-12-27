package com.example.data

import com.example.data.local.SurahEntity

data class MatchedArchiveSurah(
    val surahIds: List<Int>,
    val surahNames: List<String>,
    val isMultiSurah: Boolean,
    val displayTitle: String?,
    val containsMuawwidhat: Boolean = false
)

/**
 * Matches real archive.org MP3 file names to Quran surahs strictly by inspecting the Arabic surah
 * names inside the file name (never by the leading number). Skips dua and ruqyah files.
 */
object ArchiveSurahMatcher {

    private val diacriticsAndMarks = Regex("[\u064B-\u065F\u0670\u0640]")
    private val nonWordSeparators = Regex("[^\\p{L}\\p{N}\\s]")
    private val multiSpace = Regex("\\s+")

    private val skipKeywords = listOf(
        "الدعاء",
        "دعاء",
        "ادعيه",
        "الرقيه الشرعيه",
        "رقيه شرعيه",
        "ruqiah",
        "ruqyah"
    )

    private val singleLetterSurahIds = setOf(38, 50, 68) // ص، ق، ن

    fun normalizeArabic(raw: String): String {
        val withoutExt = raw.substringBeforeLast('.', raw)
        return withoutExt
            .replace(diacriticsAndMarks, "")
            .replace("أ", "ا")
            .replace("إ", "ا")
            .replace("آ", "ا")
            .replace("ٱ", "ا")
            .replace("ى", "ي")
            .replace("ة", "ه")
            .replace("ؤ", "و")
            .replace("ئ", "ي")
            .replace("_", " ")
            .replace(nonWordSeparators, " ")
            .replace(multiSpace, " ")
            .trim()
            .lowercase()
    }

    /**
     * Parses a filename strictly by Arabic surah names against the real Arabic suwar list
     * fetched from mp3quran.net/api/v3/suwar?language=ar.
     * Returns null for dua/ruqyah files or files whose Arabic surah name cannot be identified.
     */
    fun matchFileName(fileName: String, arabicSuwar: List<SurahEntity>): MatchedArchiveSurah? {
        if (!fileName.endsWith(".mp3", ignoreCase = true)) return null
        val norm = normalizeArabic(fileName)
        if (norm.isEmpty()) return null

        val hasSurahWord = Regex("(?:^|\\s)سوره(?:\\s|$)").containsMatchIn(norm)

        // Skip standalone Dua & Ruqyah files (keep actual surahs like "سورة البقرة كاملة ... - رقية للبيت")
        if (!hasSurahWord && skipKeywords.any { norm.contains(it) }) {
            return null
        }

        // Check for "المعوذات" (Al-Ikhlas, Al-Falaq, An-Nas)
        val hasMuawwidhat = Regex("(?:^|\\s)(?:و)?(?:ال)?معوذات(?:\\s|$)").containsMatchIn(norm)

        // Sort longest names first so multi-word names match accurately
        val matchesWithPos = mutableListOf<Triple<Int, Int, String>>() // (position, surahId, displayName)
        val sortedSuwar = arabicSuwar.sortedByDescending { normalizeArabic(it.name).length }

        for (surah in sortedSuwar) {
            val baseNorm = normalizeArabic(surah.name)
            if (baseNorm.isEmpty()) continue
            val bareNorm = if (baseNorm.startsWith("ال") && baseNorm.length > 3) {
                baseNorm.removePrefix("ال")
            } else {
                baseNorm
            }

            // Guard single-letter surahs (ص، ق، ن) so they only match right after "سوره"
            val match = if (surah.id in singleLetterSurahIds) {
                Regex("(?:^|\\s)سوره\\s+$baseNorm(?:\\s|$)").find(norm)
            } else {
                val pattern = buildString {
                    append("(?:^|\\s)")
                    append("(?:و)?")
                    if (bareNorm != baseNorm) {
                        append("(?:ال)?")
                        append(Regex.escape(bareNorm))
                    } else {
                        append(Regex.escape(baseNorm))
                    }
                    append("(?:\\s|$)")
                }
                Regex(pattern).find(norm)
            }

            if (match != null) {
                // Avoid double-matching the same span or matching a name embedded inside another word
                val alreadyCovered = matchesWithPos.any { (pos, existingId, _) ->
                    existingId == surah.id || kotlin.math.abs(pos - match.range.first) == 0
                }
                if (!alreadyCovered) {
                    matchesWithPos += Triple(match.range.first, surah.id, surah.name.trim())
                }
            }
        }

        val ordered = matchesWithPos.sortedBy { it.first }
        if (ordered.isEmpty() && !hasMuawwidhat) return null

        val ids = ordered.map { it.second }.toMutableList()
        val names = ordered.map { it.third }.toMutableList()

        val isMulti = ordered.size > 1 || (ordered.isNotEmpty() && hasMuawwidhat) || hasMuawwidhat
        val label = if (isMulti) {
            buildString {
                append(names.joinToString("، "))
                if (hasMuawwidhat) {
                    if (isNotEmpty()) append("، ")
                    append("المعوذات")
                }
            }
        } else {
            null
        }

        return MatchedArchiveSurah(
            surahIds = ids.distinct(),
            surahNames = names,
            isMultiSurah = isMulti,
            displayTitle = label,
            containsMuawwidhat = hasMuawwidhat
        )
    }
}
