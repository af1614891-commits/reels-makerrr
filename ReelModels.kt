package com.ahmed.reelscutterstudio

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

enum class SpeechVisualTheme {
    WARM_EDITORIAL,
    VERSE_GOLD,
    REFLECTION_EMERALD
}

data class CaptionChunk(
    val id: Int,
    val words: List<String>,
    val startMs: Long,
    val endMs: Long,
    val isQuranVerse: Boolean = false,
    val highlightWordIndex: Int = 0,
    val visualTheme: SpeechVisualTheme = SpeechVisualTheme.WARM_EDITORIAL,
    val shrinkRightOnEnd: Boolean = false
)

data class CandidateReel(
    val id: String,
    val indexNumber: Int,
    val title: String,
    val hook: String,
    val startMs: Long,
    val endMs: Long,
    val scorePercent: Int,
    val reason: String,
    val chunks: List<CaptionChunk>
) {
    val durationMs: Long
        get() = max(2000L, endMs - startMs)
}

data class RenderedClipResult(
    val clipId: String,
    val label: String,
    val outputPath: String,
    val durationSec: Long
)

data class UpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val hasUpdate: Boolean,
    val apkUrl: String,
    val notes: String
)

object ReelExtractorEngine {

    fun formatTime(ms: Long): String {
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

    fun extractCandidatesFromDuration(
        sourceDurationMs: Long,
        optionalTranscript: String = "",
        geminiSuggestions: List<Triple<Int, String, String>> = emptyList()
    ): List<CandidateReel> {
        val safeDuration = max(15_000L, sourceDurationMs)
        val candidateCount = when {
            safeDuration < 45_000L -> 2
            safeDuration < 5 * 60_000L -> 3
            else -> 4
        }

        val slotSize = safeDuration / candidateCount
        val results = mutableListOf<CandidateReel>()

        for (i in 0 until candidateCount) {
            val segStart = i * slotSize + min(10_000L, slotSize / 8L)
            val idealLen = when {
                safeDuration < 60_000L -> max(6_000L, safeDuration / candidateCount)
                else -> min(35_000L, max(12_000L, slotSize / 3L))
            }
            val segEnd = min(safeDuration, segStart + idealLen)
            val actualSpan = max(3_000L, segEnd - segStart)

            val aiMatch = geminiSuggestions.firstOrNull { it.first == i + 1 }

            val sourceText = when {
                aiMatch != null && aiMatch.third.isNotBlank() -> aiMatch.third.trim()
                i == 0 && optionalTranscript.isNotBlank() -> optionalTranscript.trim()
                else -> "مقطع رقم ${i + 1} من ${formatTime(segStart)} إلى ${formatTime(segEnd)}"
            }

            val chunks = buildTwoToFourWordChunks(
                text = sourceText,
                startMs = segStart,
                durationMs = actualSpan
            )

            val hookText = chunks.firstOrNull()?.words?.joinToString(" ")
                ?: "نقطة محورية ${i + 1}"
            val score = (86 + ((i * 4) % 12)).coerceIn(80, 98)
            val reason = aiMatch?.second?.takeIf { it.isNotBlank() }
                ?: "نطاق زمني مختار بأسلوب النور الهادي"

            results.add(
                CandidateReel(
                    id = "REEL_${i + 1}",
                    indexNumber = i + 1,
                    title = "الريل ${i + 1} • ${formatTime(segStart)}",
                    hook = hookText,
                    startMs = segStart,
                    endMs = segStart + actualSpan,
                    scorePercent = score,
                    reason = reason,
                    chunks = chunks
                )
            )
        }

        return results
    }

    fun buildTwoToFourWordChunks(
        text: String,
        startMs: Long,
        durationMs: Long,
        shrinkEveryNChunks: Int = 3
    ): List<CaptionChunk> {
        val normalized = text.trim().replace(Regex("\\s+"), " ")
        if (normalized.isEmpty()) return emptyList()

        val tokens = normalized.split(" ").filter { it.isNotBlank() }
        val groups = mutableListOf<Pair<List<String>, Boolean>>()
        var idx = 0

        while (idx < tokens.size) {
            val current = tokens[idx]
            val isVerseStart = current.startsWith("«") || current.startsWith("﴿") || current == "[آية]"
            if (isVerseStart) {
                val verseWords = mutableListOf<String>()
                var closed = false
                while (idx < tokens.size && !closed) {
                    val cleanWord = tokens[idx].removePrefix("[آية]").trim()
                    if (cleanWord.isNotEmpty()) verseWords.add(cleanWord)
                    if (cleanWord.endsWith("»") || cleanWord.endsWith("﴾")) closed = true
                    idx++
                }
                var pos = 0
                while (pos < verseWords.size) {
                    val rem = verseWords.size - pos
                    val take = if (rem <= 4) rem else 3
                    groups.add(verseWords.subList(pos, pos + take) to true)
                    pos += take
                }
            } else {
                val rem = tokens.size - idx
                val take = when {
                    rem <= 4 -> rem
                    rem == 5 -> 3
                    rem == 8 -> 4
                    else -> min(3, rem)
                }
                groups.add(tokens.subList(idx, idx + take) to false)
                idx += take
            }
        }

        val totalWords = max(1, groups.sumOf { it.first.size })
        val msPerWord = max(250.0, durationMs.toDouble() / totalWords.toDouble())
        var cursor = startMs

        return groups.mapIndexed { i, (words, isVerse) ->
            val chunkDur = max(650L, ceil(words.size * msPerWord).toLong())
            val cStart = cursor
            val cEnd = cStart + chunkDur
            cursor = cEnd

            val shrinkRight = shrinkEveryNChunks > 0 &&
                ((i + 1) % shrinkEveryNChunks == 0) &&
                (i < groups.lastIndex)

            val theme = if (isVerse) SpeechVisualTheme.VERSE_GOLD else SpeechVisualTheme.WARM_EDITORIAL
            val highlightIdx = if (words.size >= 3) 1 else 0

            CaptionChunk(
                id = i + 1,
                words = words,
                startMs = cStart,
                endMs = cEnd,
                isQuranVerse = isVerse,
                highlightWordIndex = highlightIdx,
                visualTheme = theme,
                shrinkRightOnEnd = shrinkRight
            )
        }
    }
}
