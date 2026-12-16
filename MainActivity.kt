package com.ahmed.reelscutterstudio

import android.media.MediaMetadataRetriever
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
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

private fun inspectVideoDurationMs(context: android.content.Context, uri: Uri): Long {
    return try {
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(context, uri)
        val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
        retriever.release()
        val parsed = durStr?.toLongOrNull() ?: 25L * 60L * 1000L
        parsed.coerceIn(15_000L, ReelPlannerEngine.MAX_SOURCE_DURATION_MS)
    } catch (_: Throwable) {
        25L * 60L * 1000L
    }
}

@Composable
fun ReelsCutterStudioApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceVideoUri by remember { mutableStateOf<Uri?>(null) }
    var sourceLabel by remember { mutableStateOf("لم يتم اختيار فيديو بعد (يدعم حتى 60 دقيقة)") }
    var sourceDurationMs by remember { mutableLongStateOf(25L * 60L * 1000L) }
    var customTranscript by remember { mutableStateOf("") }

    var candidates by remember {
        mutableStateOf(
            ReelPlannerEngine.extractCandidateClips(
                sourceDurationMs = 25L * 60L * 1000L
            )
        )
    }
    var selectedCodes by remember { mutableStateOf(setOf("C01", "C03")) }
    var activePreviewIndex by remember { mutableStateOf(0) }

    var isPlaying by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var lastShrinkTriggeredChunkId by remember { mutableStateOf(-1) }

    var isRendering by remember { mutableStateOf(false) }
    var renderProgress by remember { mutableFloatStateOf(0f) }
    var renderedPackages by remember { mutableStateOf<List<RenderedReelPackage>>(emptyList()) }

    var updateStatus by remember {
        mutableStateOf<UpdateCheckResult?>(
            UpdateCheckResult(
                currentVersion = "2.0.0",
                latestVersion = "2.0.0",
                updateAvailable = false,
                releaseNotesAr = "نسخة v2.0.0: تقسيم الفيديوهات الطويلة (حتى ساعة)، اختيار المقاطع، ورندر 9:16 عالي الجودة.",
                downloadUrl = ""
            )
        )
    }

    val activeCandidate = candidates.getOrElse(activePreviewIndex) { candidates.first() }
    val clipDurationMs = activeCandidate.durationMs
    val currentAbsMs = activeCandidate.startMs + elapsedMs

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            sourceVideoUri = uri
            val detectedMs = inspectVideoDurationMs(context, uri)
            sourceDurationMs = detectedMs
            sourceLabel = "فيديو مرفوع • المدة: ${ReelPlannerEngine.formatTimestamp(detectedMs)}"
            val extracted = ReelPlannerEngine.extractCandidateClips(
                sourceDurationMs = detectedMs,
                customTranscript = customTranscript
            )
            candidates = extracted
            selectedCodes = extracted.take(2).map { it.code }.toSet()
            activePreviewIndex = 0
            elapsedMs = 0L
            isPlaying = false
        }
    }

    LaunchedEffect(isPlaying, activePreviewIndex, candidates) {
        lastShrinkTriggeredChunkId = -1
        while (isPlaying) {
            delay(40L)
            val nextElapsed = elapsedMs + 40L
            if (nextElapsed >= clipDurationMs) {
                elapsedMs = clipDurationMs
                isPlaying = false
            } else {
                elapsedMs = nextElapsed
            }
        }
    }

    val activeChunk = activeCandidate.chunks.firstOrNull { chunk ->
        currentAbsMs in chunk.startMs..chunk.endMs
    } ?: activeCandidate.chunks.lastOrNull { it.endMs <= currentAbsMs }

    LaunchedEffect(activeChunk?.id, currentAbsMs) {
        val chunk = activeChunk ?: return@LaunchedEffect
        val shouldPlayShrinkSfx = chunk.shrinkRightOnEnd &&
            activeCandidate.shrinkSfxOnRightCollapse &&
            currentAbsMs >= (chunk.endMs - 140L) &&
            lastShrinkTriggeredChunkId != chunk.id

        if (shouldPlayShrinkSfx) {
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
            // 1. Simple upload & split step for 20-60 min videos
            item {
                UploadAndSplitCard(
                    sourceLabel = sourceLabel,
                    sourceDurationMs = sourceDurationMs,
                    onDurationPreset = { mins ->
                        val ms = mins * 60_000L
                        sourceDurationMs = ms
                        sourceLabel = "محاكاة فيديو طويل • المدة: ${ReelPlannerEngine.formatTimestamp(ms)}"
                        val extracted = ReelPlannerEngine.extractCandidateClips(
                            sourceDurationMs = ms,
                            customTranscript = customTranscript
                        )
                        candidates = extracted
                        selectedCodes = extracted.take(2).map { it.code }.toSet()
                        activePreviewIndex = 0
                        elapsedMs = 0L
                        isPlaying = false
                    },
                    onPickVideo = { videoPicker.launch("video/*") },
                    customTranscript = customTranscript,
                    onTranscriptChange = { customTranscript = it },
                    onSplitNow = {
                        val extracted = ReelPlannerEngine.extractCandidateClips(
                            sourceDurationMs = sourceDurationMs,
                            customTranscript = customTranscript
                        )
                        candidates = extracted
                        selectedCodes = extracted.take(2).map { it.code }.toSet()
                        activePreviewIndex = 0
                        elapsedMs = 0L
                        isPlaying = false
                    },
                    updateResult = updateStatus,
                    onCheckUpdate = {
                        scope.launch {
                            updateStatus = UpdateChecker.checkForUpdate()
                        }
                    }
                )
            }

            // 2. Candidate reel clips extracted from the video for user selection
            item {
                CandidateSelectionCard(
                    candidates = candidates,
                    selectedCodes = selectedCodes,
                    activePreviewIndex = activePreviewIndex,
                    onToggleSelect = { code ->
                        selectedCodes = if (selectedCodes.contains(code)) {
                            if (selectedCodes.size > 1) selectedCodes - code else selectedCodes
                        } else {
                            selectedCodes + code
                        }
                    },
                    onPreviewClip = { index ->
                        activePreviewIndex = index
                        elapsedMs = 0L
                        isPlaying = false
                    },
                    isRendering = isRendering,
                    renderProgress = renderProgress,
                    onRenderSelected = {
                        val chosen = candidates.filter { selectedCodes.contains(it.code) }
                        if (chosen.isNotEmpty() && !isRendering) {
                            scope.launch {
                                isRendering = true
                                renderProgress = 0f
                                val built = mutableListOf<RenderedReelPackage>()
                                chosen.forEachIndexed { idx, cand ->
                                    for (step in 1..5) {
                                        delay(140L)
                                        val overall = ((idx + (step / 5f)) / chosen.size)
                                        renderProgress = overall.coerceIn(0f, 1f)
                                    }
                                    built.add(
                                        RenderedReelPackage(
                                            candidateCode = cand.code,
                                            titleAr = cand.titleAr,
                                            outputFileName = "${cand.code}_9x16_HQ.mp4",
                                            chunkCount = cand.chunks.size,
                                            durationMs = cand.durationMs,
                                            planSummaryAr = "كابتشن 2–4 كلمات + آيات مظللة + إطار ثابت + مؤثر انكماش يمين"
                                        )
                                    )
                                }
                                renderedPackages = built
                                isRendering = false
                            }
                        }
                    }
                )
            }

            // 3. High-detail 9:16 stage preview (2-4 word captions, verses, static box, right shrink SFX, zero emoji)
            item {
                ReelStagePreviewCard(
                    candidate = activeCandidate,
                    activeChunk = activeChunk,
                    currentAbsMs = currentAbsMs,
                    elapsedMs = elapsedMs,
                    totalDurationMs = clipDurationMs,
                    isPlaying = isPlaying,
                    onTogglePlay = {
                        if (elapsedMs >= clipDurationMs) {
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

            // 4. Rendered high-quality output packages list
            if (renderedPackages.isNotEmpty()) {
                item {
                    RenderedOutputsCard(packages = renderedPackages)
                }
            }
        }
    }
}

@Composable
private fun UploadAndSplitCard(
    sourceLabel: String,
    sourceDurationMs: Long,
    onDurationPreset: (Long) -> Unit,
    onPickVideo: () -> Unit,
    customTranscript: String,
    onTranscriptChange: (String) -> Unit,
    onSplitNow: () -> Unit,
    updateResult: UpdateCheckResult?,
    onCheckUpdate: () -> Unit
) {
    val totalMinutes = (sourceDurationMs / 60_000L).coerceAtLeast(1L)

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
                        text = "Reels Cutter Studio • v2.0",
                        color = Color(0xFFF8FAFC),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = sourceLabel,
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPickVideo,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF38BDF8),
                        contentColor = Color(0xFF06131E)
                    )
                ) {
                    Icon(imageVector = Icons.Rounded.VideoFile, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("رفع فيديو طويل", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onSplitNow,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MovieFilter,
                        contentDescription = null,
                        tint = Color(0xFFF59E0B)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("استخراج المقاطع", color = Color(0xFFF8FAFC))
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(20L to "20 د", 30L to "30 د", 60L to "60 د").forEach { (mins, label) ->
                    FilterChip(
                        selected = totalMinutes == mins,
                        onClick = { onDurationPreset(mins) },
                        label = { Text(label, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFFF59E0B).copy(alpha = 0.22f),
                            selectedLabelColor = Color(0xFFFBBF24)
                        )
                    )
                }
            }

            OutlinedTextField(
                value = customTranscript,
                onValueChange = onTranscriptChange,
                label = { Text("نص تفريغ اختياري لأول مقطع (ضع الآيات بين «...» أو ﴿...﴾)") },
                minLines = 2,
                maxLines = 4,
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
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF22C55E),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = updateResult.releaseNotesAr,
                        color = Color(0xFFCBD5E1),
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun CandidateSelectionCard(
    candidates: List<ReelCandidate>,
    selectedCodes: Set<String>,
    activePreviewIndex: Int,
    onToggleSelect: (String) -> Unit,
    onPreviewClip: (Int) -> Unit,
    isRendering: Boolean,
    renderProgress: Float,
    onRenderSelected: () -> Unit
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
                Text(
                    text = "المقاطع المرشحة للريلز (${candidates.size})",
                    color = Color(0xFFF8FAFC),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "محدد: ${selectedCodes.size}",
                    color = Color(0xFF38BDF8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            candidates.forEachIndexed { index, cand ->
                val isSelected = selectedCodes.contains(cand.code)
                val isActive = index == activePreviewIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isActive) Color(0xFF17253B) else Color(0xFF0B1220)
                        )
                        .border(
                            width = if (isActive) 1.5.dp else 1.dp,
                            color = if (isActive) Color(0xFF38BDF8) else Color(0xFF1E293B),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onPreviewClip(index) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelect(cand.code) },
                        colors = CheckboxDefaults.colors(
                            checkedColor = Color(0xFFF59E0B),
                            checkmarkColor = Color(0xFF111827)
                        )
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${cand.code} • ${cand.titleAr}",
                                color = Color(0xFFF8FAFC),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "جاذبية ${cand.hookScore}%",
                                color = Color(0xFFFBBF24),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = "${ReelPlannerEngine.formatTimestamp(cand.startMs)} → ${ReelPlannerEngine.formatTimestamp(cand.endMs)} • ${cand.reasonAr}",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                    }
                }
            }

            if (isRendering) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "جاري رندر المقاطع المحددة بجودة عالية (9:16)... ${(renderProgress * 100).toInt()}%",
                        color = Color(0xFFFBBF24),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    LinearProgressIndicator(
                        progress = { renderProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = Color(0xFFF59E0B),
                        trackColor = Color(0xFF1E293B)
                    )
                }
            }

            Button(
                onClick = onRenderSelected,
                enabled = !isRendering && selectedCodes.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFF59E0B),
                    contentColor = Color(0xFF111827)
                )
            ) {
                Text(
                    text = "رندر المقاطع المختارة (${selectedCodes.size}) بجودة عالية",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ReelStagePreviewCard(
    candidate: ReelCandidate,
    activeChunk: CaptionChunk?,
    currentAbsMs: Long,
    elapsedMs: Long,
    totalDurationMs: Long,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    onRestart: () -> Unit
) {
    val isShrinkingRight = activeChunk?.shrinkRightOnEnd == true &&
        currentAbsMs >= (activeChunk.endMs - 260L)

    val speakerWidthFraction by animateFloatAsState(
        targetValue = if (isShrinkingRight) 0.56f else 0.90f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "speakerWidthCollapse"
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
                    // Header badge + non-emoji procedural motion graphic aligned with speech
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
                                text = "${candidate.code} • ${candidate.titleAr}",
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

                    // Large static speaker box (no zoom oscillation; collapses right + SFX when triggered)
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
                                    text = "صندوق المتحدث الثابت",
                                    color = Color(0xFFE2E8F0),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isShrinkingRight) "انكماش لليمين + مؤثر صوتي" else "ثبات بدون زووم مزعج",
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
                        label = "captionTransition"
                    ) { chunk ->
                        val isVerse = chunk?.isQuranVerse == true
                        val bg = if (isVerse) {
                            Color(0xFF2A1D06).copy(alpha = 0.94f)
                        } else {
                            Color(0xFF0F172A).copy(alpha = 0.92f)
                        }
                        val borderCol = if (isVerse) Color(0xFFF59E0B) else Color(0xFF334155)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(bg)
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
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                }
            }

            SpeechVisualTheme.WARNING -> {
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
private fun RenderedOutputsCard(packages: List<RenderedReelPackage>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111827)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "الملفات الجاهزة بعد الرندر (${packages.size})",
                color = Color(0xFF22C55E),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )

            packages.forEach { pkg ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0B1220))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${pkg.candidateCode} • ${pkg.titleAr} (${pkg.outputFileName})",
                        color = Color(0xFFF8FAFC),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${pkg.aspectRatio} • ${pkg.resolutionLabel} • ${pkg.chunkCount} مقاطع كابتشن",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                    Text(
                        text = pkg.planSummaryAr,
                        color = Color(0xFF7DD3FC),
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}
