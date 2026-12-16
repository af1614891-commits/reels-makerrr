package com.ahmed.reelscutterstudio

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val DarkStudioColors = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF06131E),
    secondary = Color(0xFFF59E0B),
    onSecondary = Color(0xFF1A1002),
    background = Color(0xFF090D16),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1B2538),
    onSurfaceVariant = Color(0xFFCBD5E1)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = DarkStudioColors) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ReelsCutterStudioApp()
                }
            }
        }
    }
}

@Composable
fun ReelsCutterStudioApp() {
    val scope = rememberCoroutineScope()
    var plans by remember { mutableStateOf(ReelPlannerEngine.defaultSamplePlans()) }
    var selectedClipIndex by remember { mutableStateOf(0) }
    var isPlaying by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var selectedVideoUri by remember { mutableStateOf<Uri?>(null) }
    var transcriptInput by remember {
        mutableStateOf(
            "لحظة خروج الروح «وَلَوْ تَرَى إِذِ الظَّالِمُونَ فِي غَمَرَاتِ الْمَوْتِ» استعدادك اليوم يحدد المشهد"
        )
    }
    var customTitleInput by remember { mutableStateOf("استقبال الملائكة أم الشرطة؟") }
    var updateStatus by remember {
        mutableStateOf<UpdateCheckResult?>(
            UpdateCheckResult(
                currentVersion = "1.0.0",
                latestVersion = "1.0.0",
                updateAvailable = false,
                releaseNotesAr = "نسخة نظيفة جاهزة للبناء والاختبار.",
                downloadUrl = ""
            )
        )
    }
    var lastShrinkTriggeredChunkId by remember { mutableStateOf(-1) }

    val activePlan = plans.getOrElse(selectedClipIndex) { plans.first() }
    val clipStart = activePlan.startMs
    val clipEnd = maxOf(clipStart + 1000L, activePlan.endMs)
    val currentAbsMs = clipStart + elapsedMs

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedVideoUri = uri
        }
    }

    LaunchedEffect(isPlaying, selectedClipIndex, plans) {
        lastShrinkTriggeredChunkId = -1
        while (isPlaying) {
            delay(40L)
            val nextElapsed = elapsedMs + 40L
            val duration = clipEnd - clipStart
            if (nextElapsed >= duration) {
                elapsedMs = duration
                isPlaying = false
            } else {
                elapsedMs = nextElapsed
            }
        }
    }

    val activeChunk = activePlan.chunks.firstOrNull { chunk ->
        currentAbsMs in chunk.startMs..chunk.endMs
    } ?: activePlan.chunks.lastOrNull { it.endMs <= currentAbsMs }

    LaunchedEffect(activeChunk?.id, currentAbsMs) {
        val chunk = activeChunk ?: return@LaunchedEffect
        val nearEndOfShrinkChunk = chunk.shrinkRightOnEnd &&
            activePlan.shrinkSfxOnRightCollapse &&
            currentAbsMs >= (chunk.endMs - 140L) &&
            lastShrinkTriggeredChunkId != chunk.id

        if (nearEndOfShrinkChunk) {
            lastShrinkTriggeredChunkId = chunk.id
            scope.launch {
                SoundEffects.playRightShrinkSfx()
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                TopHeaderBar(
                    onPickVideo = { videoPicker.launch("video/*") },
                    selectedVideoUri = selectedVideoUri,
                    onCheckUpdate = {
                        scope.launch {
                            updateStatus = UpdateChecker.checkForUpdate()
                        }
                    },
                    updateResult = updateStatus
                )
            }

            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(plans.size) { index ->
                        val item = plans[index]
                        val selected = index == selectedClipIndex
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedClipIndex = index
                                elapsedMs = 0L
                                isPlaying = false
                            },
                            label = {
                                Text(
                                    text = "${item.clipCode} • ${item.titleAr}",
                                    maxLines = 1,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF38BDF8).copy(alpha = 0.22f),
                                selectedLabelColor = Color(0xFF7DD3FC)
                            )
                        )
                    }
                }
            }

            item {
                ReelPreviewStage(
                    plan = activePlan,
                    activeChunk = activeChunk,
                    elapsedMs = elapsedMs,
                    totalDurationMs = clipEnd - clipStart,
                    isPlaying = isPlaying,
                    onTogglePlay = {
                        if (elapsedMs >= (clipEnd - clipStart)) {
                            elapsedMs = 0L
                        }
                        isPlaying = !isPlaying
                    },
                    onRestart = {
                        elapsedMs = 0L
                        isPlaying = true
                    }
                )
            }

            item {
                TranscriptComposerCard(
                    titleInput = customTitleInput,
                    onTitleChange = { customTitleInput = it },
                    transcriptInput = transcriptInput,
                    onTranscriptChange = { transcriptInput = it },
                    onGenerateClip = {
                        val updatedPlan = ReelPlannerEngine.buildPlanFromTranscript(
                            clipCode = activePlan.clipCode,
                            titleAr = customTitleInput.ifBlank { activePlan.titleAr },
                            rawTranscript = transcriptInput,
                            startMs = 0L,
                            totalDurationMs = 14000L
                        )
                        val mutable = plans.toMutableList()
                        mutable[selectedClipIndex] = updatedPlan
                        plans = mutable
                        elapsedMs = 0L
                        isPlaying = true
                    }
                )
            }
        }
    }
}

@Composable
private fun TopHeaderBar(
    onPickVideo: () -> Unit,
    selectedVideoUri: Uri?,
    onCheckUpdate: () -> Unit,
    updateResult: UpdateCheckResult?
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111827)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Reels Cutter Studio",
                        color = Color(0xFFF8FAFC),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (selectedVideoUri != null) {
                            "تم اختيار فيديو المصدر وجاهز للتقطيع"
                        } else {
                            "9:16 • كابتشن 2–4 كلمات • صندوق ثابت • مؤثر انكماش يمين"
                        },
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(
                        onClick = onPickVideo,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF1E293B))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VideoLibrary,
                            contentDescription = "اختيار فيديو",
                            tint = Color(0xFF38BDF8)
                        )
                    }
                    IconButton(
                        onClick = onCheckUpdate,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF1E293B))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = "فحص التحديثات",
                            tint = Color(0xFFF59E0B)
                        )
                    }
                }
            }

            if (updateResult != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B1220))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (updateResult.updateAvailable) {
                            Icons.Rounded.SystemUpdate
                        } else {
                            Icons.Rounded.CheckCircle
                        },
                        contentDescription = null,
                        tint = if (updateResult.updateAvailable) Color(0xFFF59E0B) else Color(0xFF22C55E),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "إصدار ${updateResult.currentVersion}: ${updateResult.releaseNotesAr}",
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ReelPreviewStage(
    plan: ReelClipPlan,
    activeChunk: CaptionChunk?,
    elapsedMs: Long,
    totalDurationMs: Long,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    onRestart: () -> Unit
) {
    val isShrinkingRight = activeChunk?.shrinkRightOnEnd == true &&
        (elapsedMs + plan.startMs) >= (activeChunk.endMs - 260L)

    val speakerWidthFraction by animateFloatAsState(
        targetValue = if (isShrinkingRight) 0.56f else 0.90f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "speakerShrinkWidth"
    )

    val speakerAlignmentBias by animateFloatAsState(
        targetValue = if (isShrinkingRight) 0.78f else 0f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "speakerShrinkRightBias"
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111827)),
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 9:16 Vertical Stage
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .aspectRatio(9f / 16f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF0B1324),
                                Color(0xFF111C33),
                                Color(0xFF090E1A)
                            )
                        )
                    )
                    .border(1.5.dp, Color(0xFF23324D), RoundedCornerShape(20.dp))
                    .padding(12.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Top clip badge + non-emoji procedural speech motion graphic
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "${plan.clipCode} • ${plan.titleAr}",
                                color = Color(0xFFE2E8F0),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        ProceduralSpeechGraphic(
                            theme = activeChunk?.visualTheme ?: SpeechVisualTheme.REFLECTION,
                            timeMs = elapsedMs,
                            modifier = Modifier.size(44.dp)
                        )
                    }

                    // Large static speaker box (no zoom oscillation; collapses right when triggered)
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(speakerWidthFraction)
                                .height(150.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(Color(0xFF17253B), Color(0xFF0F172A))
                                    )
                                )
                                .border(
                                    width = if (activeChunk?.isQuranVerse == true) 2.dp else 1.dp,
                                    color = if (activeChunk?.isQuranVerse == true) {
                                        Color(0xFFF59E0B)
                                    } else {
                                        Color(0xFF38BDF8).copy(alpha = 0.55f)
                                    },
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .padding(10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = Color(0xFF38BDF8),
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = "إطار المتحدث الثابت",
                                    color = Color(0xFFE2E8F0),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isShrinkingRight) "انكماش لليمين + SFX" else "بدون زووم متذبذب",
                                    color = if (isShrinkingRight) Color(0xFFF59E0B) else Color(0xFF94A3B8),
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }

                    // 2-4 word millisecond-synced caption box with Quran verse highlight & transitions
                    AnimatedContent(
                        targetState = activeChunk,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(140)) togetherWith
                                fadeOut(animationSpec = tween(110))
                        },
                        label = "captionChunkTransition"
                    ) { chunk ->
                        val isVerse = chunk?.isQuranVerse == true
                        val containerBg = if (isVerse) {
                            Color(0xFF2A1D06).copy(alpha = 0.94f)
                        } else {
                            Color(0xFF0F172A).copy(alpha = 0.92f)
                        }
                        val borderCol = if (isVerse) {
                            Color(0xFFF59E0B)
                        } else {
                            Color(0xFF334155)
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(containerBg)
                                .border(1.2.dp, borderCol, RoundedCornerShape(14.dp))
                                .padding(horizontal = 10.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (chunk == null || chunk.words.isEmpty()) {
                                Text(
                                    text = "اضغط تشغيل لمعاينة الكابتشن (2–4 كلمات)",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                            } else {
                                StyledCaptionWords(chunk = chunk)
                            }
                        }
                    }
                }
            }

            // Playback controls & ms readout
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onTogglePlay,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF38BDF8),
                            contentColor = Color(0xFF06131E)
                        )
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isPlaying) "إيقاف" else "تشغيل",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    IconButton(
                        onClick = onRestart,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF1E293B))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "إعادة",
                            tint = Color(0xFFE2E8F0)
                        )
                    }
                }

                Text(
                    text = "${elapsedMs} ms / ${totalDurationMs} ms",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun StyledCaptionWords(chunk: CaptionChunk) {
    val baseFontFamily = when {
        chunk.isQuranVerse -> FontFamily.Serif
        chunk.visualTheme == SpeechVisualTheme.ACTION -> FontFamily.SansSerif
        else -> FontFamily.SansSerif
    }

    val annotated = buildAnnotatedString {
        chunk.words.forEachIndexed { i, word ->
            val isHighlighted = i == chunk.highlightWordIndex
            val color = when {
                chunk.isQuranVerse && isHighlighted -> Color(0xFFFDE68A)
                chunk.isQuranVerse -> Color(0xFFFBBF24)
                isHighlighted -> Color(0xFF38BDF8)
                else -> Color(0xFFF8FAFC)
            }
            val weight = when {
                isHighlighted || chunk.isQuranVerse -> FontWeight.ExtraBold
                else -> FontWeight.Medium
            }
            val fontSize = when {
                chunk.isQuranVerse && isHighlighted -> 21.sp
                chunk.isQuranVerse -> 19.sp
                isHighlighted -> 20.sp
                else -> 18.sp
            }
            val fontStyle = if (chunk.isQuranVerse) FontStyle.Italic else FontStyle.Normal

            withStyle(
                style = SpanStyle(
                    color = color,
                    fontWeight = weight,
                    fontSize = fontSize,
                    fontFamily = baseFontFamily,
                    fontStyle = fontStyle,
                    background = if (chunk.isQuranVerse && isHighlighted) {
                        Color(0xFF92400E).copy(alpha = 0.55f)
                    } else {
                        Color.Transparent
                    }
                )
            ) {
                append(word)
            }
            if (i < chunk.words.lastIndex) {
                append(" ")
            }
        }
    }

    Text(
        text = annotated,
        textAlign = TextAlign.Center,
        lineHeight = 28.sp
    )
}

/**
 * Purely geometric/procedural speech-aligned motion graphic (zero emojis, zero text overlap).
 */
@Composable
private fun ProceduralSpeechGraphic(
    theme: SpeechVisualTheme,
    timeMs: Long,
    modifier: Modifier = Modifier
) {
    val phase = (timeMs % 2000L) / 2000f
    val angleRad = (phase * 2.0 * PI).toFloat()

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val center = Offset(w / 2f, h / 2f)
        val radius = minOf(w, h) * 0.36f

        when (theme) {
            SpeechVisualTheme.VERSE -> {
                // Rotating geometric octagon/ring accent
                drawCircle(
                    color = Color(0xFFF59E0B).copy(alpha = 0.28f),
                    radius = radius,
                    center = center,
                    style = Stroke(width = 2.5f)
                )
                for (k in 0..3) {
                    val a = angleRad + (k * PI / 2).toFloat()
                    val end = Offset(
                        center.x + cos(a) * radius,
                        center.y + sin(a) * radius
                    )
                    drawLine(
                        color = Color(0xFFFBBF24),
                        start = center,
                        end = end,
                        strokeWidth = 2.5f,
                        cap = StrokeCap.Round
                    )
                }
            }

            SpeechVisualTheme.ACTION -> {
                // Forward progress bars aligned with speech cadence
                val barWidth = w * 0.16f
                val gap = w * 0.08f
                val startX = w * 0.16f
                for (b in 0..2) {
                    val pulse = 0.4f + 0.6f * ((sin(angleRad + b * 0.9f) + 1f) * 0.5f)
                    val barH = h * (0.28f + 0.52f * pulse)
                    drawRoundRect(
                        color = Color(0xFF38BDF8),
                        topLeft = Offset(startX + b * (barWidth + gap), h - barH - h * 0.12f),
                        size = Size(barWidth, barH),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f)
                    )
                }
            }

            SpeechVisualTheme.WARNING -> {
                // Pulsing alert ring without exclamation emojis
                val pulseRadius = radius * (0.75f + 0.25f * sin(angleRad))
                drawCircle(
                    color = Color(0xFFEF4444),
                    radius = pulseRadius,
                    center = center,
                    style = Stroke(width = 3f)
                )
                drawCircle(
                    color = Color(0xFFF59E0B),
                    radius = radius * 0.32f,
                    center = center
                )
            }

            SpeechVisualTheme.REFLECTION -> {
                // Calm expanding concentric arcs
                drawCircle(
                    color = Color(0xFF38BDF8).copy(alpha = 0.45f),
                    radius = radius * 0.65f,
                    center = center,
                    style = Stroke(width = 2f)
                )
                drawCircle(
                    color = Color(0xFF818CF8).copy(alpha = 0.75f),
                    radius = radius,
                    center = center,
                    style = Stroke(width = 2.5f)
                )
            }
        }
    }
}

@Composable
private fun TranscriptComposerCard(
    titleInput: String,
    onTitleChange: (String) -> Unit,
    transcriptInput: String,
    onTranscriptChange: (String) -> Unit,
    onGenerateClip: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111827)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "توليد مقطع وتقسيم كابتشن (2–4 كلمات)",
                color = Color(0xFFF8FAFC),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = titleInput,
                onValueChange = onTitleChange,
                label = { Text("عنوان المقطع") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF38BDF8),
                    unfocusedBorderColor = Color(0xFF334155),
                    focusedTextColor = Color(0xFFF8FAFC),
                    unfocusedTextColor = Color(0xFFF8FAFC),
                    focusedLabelColor = Color(0xFF38BDF8),
                    unfocusedLabelColor = Color(0xFF94A3B8)
                )
            )

            OutlinedTextField(
                value = transcriptInput,
                onValueChange = onTranscriptChange,
                label = { Text("النص أو التفريغ الصوتي (ضع الآيات بين «...» أو ﴿...﴾)") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF38BDF8),
                    unfocusedBorderColor = Color(0xFF334155),
                    focusedTextColor = Color(0xFFF8FAFC),
                    unfocusedTextColor = Color(0xFFF8FAFC),
                    focusedLabelColor = Color(0xFF38BDF8),
                    unfocusedLabelColor = Color(0xFF94A3B8)
                )
            )

            Button(
                onClick = onGenerateClip,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFF59E0B),
                    contentColor = Color(0xFF111827)
                )
            ) {
                Text(
                    text = "تحديث المقطع وتشغيل المعاينة",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
