package com.ahmed.reelscutterstudio

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

enum class SpeechVisualTheme(val labelAr: String) {
    REFLECTION("تأمل وخشوع"),
    ACTION("خطة عملية"),
    WARNING("تنبيه وتحذير"),
    VERSE("آية قرآنية")
}

data class CaptionChunk(
    val id: Int,
    val words: List<String>,
    val startMs: Long,
    val endMs: Long,
    val isQuranVerse: Boolean = false,
    val highlightWordIndex: Int = -1,
    val visualTheme: SpeechVisualTheme = SpeechVisualTheme.REFLECTION,
    val shrinkRightOnEnd: Boolean = false
)

data class ReelClipPlan(
    val clipCode: String,
    val titleAr: String,
    val startMs: Long,
    val endMs: Long,
    val speakerStaticBox: Boolean = true,
    val zoomOscillationEnabled: Boolean = false,
    val shrinkSfxOnRightCollapse: Boolean = true,
    val chunks: List<CaptionChunk>
)

data class UpdateCheckResult(
    val currentVersion: String,
    val latestVersion: String,
    val updateAvailable: Boolean,
    val releaseNotesAr: String,
    val downloadUrl: String
)

object ReelPlannerEngine {

    /**
     * Splits raw transcript text into 2-to-4 word chunks with millisecond timing
     * and detects Quranic verse markers (e.g., enclosed in «...» or ﴿...﴾ or starting with [آية]).
     */
    fun buildPlanFromTranscript(
        clipCode: String,
        titleAr: String,
        rawTranscript: String,
        startMs: Long,
        totalDurationMs: Long,
        shrinkEveryNChunks: Int = 3
    ): ReelClipPlan {
        val cleaned = rawTranscript.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty()) {
            return ReelClipPlan(
                clipCode = clipCode,
                titleAr = titleAr,
                startMs = startMs,
                endMs = startMs + max(4000L, totalDurationMs),
                chunks = emptyList()
            )
        }

        val rawTokens = cleaned.split(" ").filter { it.isNotBlank() }
        val groupedWords = mutableListOf<Pair<List<String>, Boolean>>()
        var idx = 0

        while (idx < rawTokens.size) {
            val token = rawTokens[idx]
            val startsVerse = token.startsWith("«") || token.startsWith("﴿") || token == "[آية]"
            if (startsVerse) {
                val verseWords = mutableListOf<String>()
                var ended = false
                while (idx < rawTokens.size && !ended) {
                    val w = rawTokens[idx]
                        .removePrefix("[آية]")
                        .trim()
                    if (w.isNotEmpty()) {
                        verseWords.add(w)
                    }
                    if (w.endsWith("»") || w.endsWith("﴾")) {
                        ended = true
                    }
                    idx++
                }
                // Break long verses into 2..4 word sub-chunks so captions stay crisp
                var vPos = 0
                while (vPos < verseWords.size) {
                    val remaining = verseWords.size - vPos
                    val size = when {
                        remaining <= 4 -> remaining
                        remaining == 5 -> 3
                        else -> 3
                    }
                    groupedWords.add(verseWords.subList(vPos, vPos + size) to true)
                    vPos += size
                }
            } else {
                val remaining = rawTokens.size - idx
                // Avoid leaving a single orphan word at the end if possible
                val chunkSize = when {
                    remaining <= 4 -> remaining
                    remaining == 5 -> 3
                    remaining == 8 -> 4
                    else -> min(3, remaining)
                }
                groupedWords.add(rawTokens.subList(idx, idx + chunkSize) to false)
                idx += chunkSize
            }
        }

        val safeDuration = max(2000L, totalDurationMs)
        val totalWords = max(1, groupedWords.sumOf { it.first.size })
        val msPerWord = safeDuration.toDouble() / totalWords.toDouble()

        var cursorMs = startMs
        val chunks = groupedWords.mapIndexed { index, (words, isVerse) ->
            val wordCount = max(1, words.size)
            val durationForChunk = max(650L, ceil(wordCount * msPerWord).toLong())
            val chunkStart = cursorMs
            val chunkEnd = chunkStart + durationForChunk
            cursorMs = chunkEnd

            val shouldShrinkRight = shrinkEveryNChunks > 0 &&
                ((index + 1) % shrinkEveryNChunks == 0) &&
                (index < groupedWords.lastIndex)

            val theme = when {
                isVerse -> SpeechVisualTheme.VERSE
                words.any { it.contains("خطة") || it.contains("نجاة") || it.contains("الآن") } ->
                    SpeechVisualTheme.ACTION
                words.any { it.contains("الشرطة") || it.contains("قبرك") || it.contains("تنسيك") } ->
                    SpeechVisualTheme.WARNING
                else -> SpeechVisualTheme.REFLECTION
            }

            val highlightIdx = when {
                words.size >= 3 -> 1
                words.size == 2 -> 0
                else -> 0
            }

            CaptionChunk(
                id = index + 1,
                words = words,
                startMs = chunkStart,
                endMs = chunkEnd,
                isQuranVerse = isVerse,
                highlightWordIndex = highlightIdx,
                visualTheme = theme,
                shrinkRightOnEnd = shouldShrinkRight
            )
        }

        val finalEndMs = chunks.lastOrNull()?.endMs ?: (startMs + safeDuration)
        return ReelClipPlan(
            clipCode = clipCode,
            titleAr = titleAr,
            startMs = startMs,
            endMs = finalEndMs,
            speakerStaticBox = true,
            zoomOscillationEnabled = false,
            shrinkSfxOnRightCollapse = true,
            chunks = chunks
        )
    }

    fun defaultSamplePlans(): List<ReelClipPlan> {
        val c1 = buildPlanFromTranscript(
            clipCode = "C01",
            titleAr = "استقبال الملائكة أم الشرطة؟",
            rawTranscript = "لحظة خروج الروح «وَلَوْ تَرَى إِذِ الظَّالِمُونَ فِي غَمَرَاتِ الْمَوْتِ» استعدادك اليوم يحدد المشهد",
            startMs = 0L,
            totalDurationMs = 14000L
        )
        val c2 = buildPlanFromTranscript(
            clipCode = "C02",
            titleAr = "الخطة العملية للنجاة",
            rawTranscript = "ابدأ بخطوة صادقة اليوم محاسبة النفس وتصحيح المسار قبل فوات الأوان",
            startMs = 14000L,
            totalDurationMs = 13500L
        )
        val c3 = buildPlanFromTranscript(
            clipCode = "C03",
            titleAr = "غمسة واحدة تنسيك الدنيا",
            rawTranscript = "غمسة واحدة في الجنة تنسيك كل تعب وشقاء مررت به في الحياة الدنيا",
            startMs = 27500L,
            totalDurationMs = 13000L
        )
        val c4 = buildPlanFromTranscript(
            clipCode = "C04",
            titleAr = "أنت من تفرش قبرك الآن",
            rawTranscript = "عملك الصالح هو فراشك ونورك في القبر فاجعل غرسك اليوم عامراً بالخير",
            startMs = 40500L,
            totalDurationMs = 14000L
        )
        return listOf(c1, c2, c3, c4)
    }
}
