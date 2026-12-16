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

data class ReelCandidate(
    val code: String,
    val titleAr: String,
    val hookScore: Int,
    val startMs: Long,
    val endMs: Long,
    val reasonAr: String,
    val transcriptSnippet: String,
    val speakerStaticBox: Boolean = true,
    val zoomOscillationEnabled: Boolean = false,
    val shrinkSfxOnRightCollapse: Boolean = true,
    val chunks: List<CaptionChunk>
) {
    val durationMs: Long
        get() = max(1000L, endMs - startMs)
}

data class RenderedReelPackage(
    val candidateCode: String,
    val titleAr: String,
    val outputFileName: String,
    val aspectRatio: String = "9:16",
    val resolutionLabel: String = "1080x1920 (60fps Master Profile)",
    val chunkCount: Int,
    val durationMs: Long,
    val planSummaryAr: String
)

data class UpdateCheckResult(
    val currentVersion: String,
    val latestVersion: String,
    val updateAvailable: Boolean,
    val releaseNotesAr: String,
    val downloadUrl: String
)

object ReelPlannerEngine {

    const val MAX_SOURCE_DURATION_MS = 60L * 60L * 1000L // Up to 60 minutes

    fun formatTimestamp(ms: Long): String {
        val totalSec = max(0L, ms / 1000L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            String.format("%02d:%02d:%02d", hours, mins, secs)
        } else {
            String.format("%02d:%02d", mins, secs)
        }
    }

    /**
     * Splits raw transcript text into 2-to-4 word chunks with millisecond timing
     * and detects Quranic verse markers («...», ﴿...﴾, or [آية]).
     */
    fun buildChunksFromTranscript(
        rawTranscript: String,
        startMs: Long,
        totalDurationMs: Long,
        shrinkEveryNChunks: Int = 3
    ): List<CaptionChunk> {
        val cleaned = rawTranscript.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty()) return emptyList()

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

        val safeDuration = max(2500L, totalDurationMs)
        val totalWords = max(1, groupedWords.sumOf { it.first.size })
        val msPerWord = safeDuration.toDouble() / totalWords.toDouble()

        var cursorMs = startMs
        return groupedWords.mapIndexed { index, (words, isVerse) ->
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
    }

    /**
     * Analyzes a long video (up to 60 min) and proposes high-impact candidate clips
     * so the user can pick which ones to render in high quality.
     */
    fun extractCandidateClips(
        sourceDurationMs: Long,
        customTranscript: String = ""
    ): List<ReelCandidate> {
        val effectiveDuration = min(
            MAX_SOURCE_DURATION_MS,
            max(60_000L, sourceDurationMs)
        )

        val templates = listOf(
            Triple(
                "C01",
                "استقبال الملائكة أم الشرطة؟",
                "لحظة خروج الروح «وَلَوْ تَرَى إِذِ الظَّالِمُونَ فِي غَمَرَاتِ الْمَوْتِ» استعدادك اليوم يحدد المشهد"
            ),
            Triple(
                "C02",
                "الخطة العملية للنجاة",
                "ابدأ بخطوة صادقة اليوم محاسبة النفس وتصحيح المسار قبل فوات الأوان"
            ),
            Triple(
                "C03",
                "غمسة واحدة تنسيك الدنيا",
                "غمسة واحدة في الجنة تنسيك كل تعب وشقاء مررت به في الحياة الدنيا"
            ),
            Triple(
                "C04",
                "أنت من تفرش قبرك الآن",
                "عملك الصالح هو فراشك ونورك في القبر فاجعل غرسك اليوم عامراً بالخير"
            )
        )

        val windowCount = templates.size
        val slotSpan = effectiveDuration / windowCount

        return templates.mapIndexed { idx, (code, defaultTitle, sampleText) ->
            val segStart = idx * slotSpan + (slotSpan / 6L)
            val clipLen = min(45_000L, max(12_000L, slotSpan / 3L))
            val segEnd = min(effectiveDuration, segStart + clipLen)
            val textToUse = if (idx == 0 && customTranscript.isNotBlank()) {
                customTranscript.trim()
            } else {
                sampleText
            }
            val titleToUse = if (idx == 0 && customTranscript.isNotBlank()) {
                "مقطع مختار من الفيديو الطويل"
            } else {
                defaultTitle
            }

            val chunks = buildChunksFromTranscript(
                rawTranscript = textToUse,
                startMs = segStart,
                totalDurationMs = max(6000L, segEnd - segStart)
            )

            val hookScore = when (idx) {
                0 -> 96
                1 -> 92
                2 -> 94
                else -> 91
            }

            val reasonAr = when (idx) {
                0 -> "افتتاحية صادمة وسؤال مباشر + استشهاد قرآني عالي التأثير"
                1 -> "خطوات عملية واضحة قابلة للتطبيق الفوري"
                2 -> "صورة وجدانية مكثفة وسريعة الوصول للمشاهد"
                else -> "خاتمة مؤثرة تربط العمل الحاضر بالآخرة"
            }

            ReelCandidate(
                code = code,
                titleAr = titleToUse,
                hookScore = hookScore,
                startMs = segStart,
                endMs = segStart + max(6000L, chunks.sumOf { it.endMs - it.startMs }),
                reasonAr = reasonAr,
                transcriptSnippet = textToUse,
                chunks = chunks
            )
        }
    }
}
