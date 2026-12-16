package com.ahmed.reelscutterstudio

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val DarkTheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF06131E),
    secondary = Color(0xFFF59E0B),
    onSecondary = Color(0xFF1A1002),
    background = Color(0xFF090D16),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFF8FAFC)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = DarkTheme) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SimpleReelsStudioScreen()
                }
            }
        }
    }
}

@Composable
fun SimpleReelsStudioScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var videoUri by remember { mutableStateOf<Uri?>(null) }
    var sourceDurationMs by remember { mutableLongStateOf(0L) }
    var geminiApiKey by remember { mutableStateOf("") }
    var transcriptText by remember { mutableStateOf("") }

    var candidates by remember { mutableStateOf<List<CandidateReel>>(emptyList()) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    var isExtracting by remember { mutableStateOf(false) }
    var isRendering by remember { mutableStateOf(false) }
    var renderProgress by remember { mutableFloatStateOf(0f) }
    var renderStatus by remember { mutableStateOf("") }
    var renderedClips by remember { mutableStateOf<List<RenderedClipResult>>(emptyList()) }

    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }

    LaunchedEffect(Unit) {
        updateInfo = UpdateChecker.checkUpdate()
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Throwable) {
            }
            videoUri = uri
            sourceDurationMs = VideoRenderEngine.getSourceDurationMs(context, uri)
            candidates = emptyList()
            selectedIds = emptySet()
            renderedClips = emptyList()
            renderStatus = ""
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
                                text = "Reels Cutter Studio",
                                color = Color(0xFFF8FAFC),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        updateInfo = UpdateChecker.checkUpdate()
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SystemUpdate,
                                    contentDescription = null,
                                    tint = Color(0xFFF59E0B),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("تحديث", color = Color(0xFFF8FAFC), fontSize = 12.sp)
                            }
                        }

                        if (updateInfo?.hasUpdate == true) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF2B1C05))
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "إصدار جديد ${updateInfo?.latestVersion} متاح",
                                    color = Color(0xFFFBBF24),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Button(
                                    onClick = {
                                        val info = updateInfo
                                        if (info != null && info.apkUrl.isNotBlank()) {
                                            UpdateChecker.startApkDownload(context, info.apkUrl, info.latestVersion)
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFFF59E0B),
                                        contentColor = Color(0xFF111827)
                                    )
                                ) {
                                    Text("تحميل", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Button(
                            onClick = { videoPicker.launch(arrayOf("video/*")) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF38BDF8),
                                contentColor = Color(0xFF06131E)
                            )
                        ) {
                            Icon(imageVector = Icons.Rounded.UploadFile, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (videoUri == null) {
                                    "رفع الفيديو من الهاتف"
                                } else {
                                    "تغيير الفيديو (${ReelExtractorEngine.formatTime(sourceDurationMs)})"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }

                        OutlinedTextField(
                            value = geminiApiKey,
                            onValueChange = { geminiApiKey = it },
                            label = { Text("مفتاح Gemini API (لترشيح المقاطع وتجهيز الكابتشن)") },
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
                            value = transcriptText,
                            onValueChange = { transcriptText = it },
                            label = { Text("نص تفريغ أو نقاط الفيديو (ضع الآيات بين «...» أو ﴿...﴾)") },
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

                        Button(
                            onClick = {
                                val uri = videoUri ?: return@Button
                                scope.launch {
                                    isExtracting = true
                                    val dur = if (sourceDurationMs > 0L) {
                                        sourceDurationMs
                                    } else {
                                        VideoRenderEngine.getSourceDurationMs(context, uri).also {
                                            sourceDurationMs = it
                                        }
                                    }
                                    val aiSuggestions = if (geminiApiKey.isNotBlank()) {
                                        GeminiReelAssistant.suggestReelSegments(
                                            apiKey = geminiApiKey,
                                            transcriptOrNotes = transcriptText,
                                            durationMs = dur
                                        )
                                    } else {
                                        emptyList()
                                    }
                                    val extracted = ReelExtractorEngine.extractCandidatesFromDuration(
                                        sourceDurationMs = dur,
                                        optionalTranscript = transcriptText,
                                        geminiSuggestions = aiSuggestions
                                    )
                                    candidates = extracted
                                    selectedIds = extracted.map { it.id }.toSet()
                                    renderedClips = emptyList()
                                    isExtracting = false
                                    renderStatus = if (aiSuggestions.isNotEmpty()) {
                                        "تم ترشيح ${extracted.size} مقاطع بمساعدة Gemini؛ اختر ما تريد رندره."
                                    } else {
                                        "تم استخراج ${extracted.size} مقاطع مرشحة؛ اختر ما تريد رندره."
                                    }
                                }
                            },
                            enabled = videoUri != null && !isRendering && !isExtracting,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFF59E0B),
                                contentColor = Color(0xFF111827)
                            )
                        ) {
                            Icon(imageVector = Icons.Rounded.AutoAwesomeMotion, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isExtracting) {
                                    "جاري استخراج المقاطع..."
                                } else {
                                    "استخراج الفيديوهات اللي تنفع ريلز"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (candidates.isNotEmpty()) {
                item {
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
                                text = "اختر المقاطع المراد رندرها (${selectedIds.size} / ${candidates.size})",
                                color = Color(0xFFF8FAFC),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )

                            candidates.forEach { clip ->
                                val checked = selectedIds.contains(clip.id)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF0B1220))
                                        .clickable {
                                            selectedIds = if (checked) {
                                                selectedIds - clip.id
                                            } else {
                                                selectedIds + clip.id
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            selectedIds = if (isChecked) {
                                                selectedIds + clip.id
                                            } else {
                                                selectedIds - clip.id
                                            }
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = Color(0xFF38BDF8),
                                            checkmarkColor = Color(0xFF06131E)
                                        )
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${clip.id} (${ReelExtractorEngine.formatTime(clip.startMs)} → ${ReelExtractorEngine.formatTime(clip.endMs)})",
                                            color = Color(0xFFF8FAFC),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "ملاءمة الريلز: ${clip.scorePercent}% • ${clip.reason}",
                                            color = Color(0xFF94A3B8),
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }

                            if (isRendering) {
                                LinearProgressIndicator(
                                    progress = { renderProgress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = Color(0xFF38BDF8),
                                    trackColor = Color(0xFF1E293B)
                                )
                            }

                            Button(
                                onClick = {
                                    val uri = videoUri ?: return@Button
                                    val chosen = candidates.filter { selectedIds.contains(it.id) }
                                    if (chosen.isEmpty() || isRendering) return@Button

                                    scope.launch {
                                        isRendering = true
                                        renderProgress = 0f
                                        val outputs = mutableListOf<RenderedClipResult>()

                                        chosen.forEachIndexed { idx, clip ->
                                            renderStatus = "جاري رندر ${clip.id} (${idx + 1} من ${chosen.size})..."
                                            val result = VideoRenderEngine.renderCandidateToMp4(
                                                context = context,
                                                sourceUri = uri,
                                                candidate = clip,
                                                onProgress = { p ->
                                                    renderProgress = ((idx + p) / chosen.size).coerceIn(0f, 1f)
                                                }
                                            )
                                            outputs.add(result)
                                            scope.launch {
                                                SoundEffects.playRightShrinkSfx()
                                            }
                                        }

                                        renderedClips = outputs
                                        isRendering = false
                                        renderStatus = "تم رندر ${outputs.size} مقطع بنجاح."
                                    }
                                },
                                enabled = selectedIds.isNotEmpty() && !isRendering && !isExtracting,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF22C55E),
                                    contentColor = Color(0xFF052E16)
                                )
                            ) {
                                Icon(imageVector = Icons.Rounded.MovieCreation, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("رندر", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (renderStatus.isNotBlank() || renderedClips.isNotEmpty()) {
                item {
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
                            if (renderStatus.isNotBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = Color(0xFF22C55E),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = renderStatus,
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            renderedClips.forEach { out ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF0B1220))
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "${out.label} (${out.durationSec} ث)",
                                        color = Color(0xFF38BDF8),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = out.outputPath,
                                        color = Color(0xFF94A3B8),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
