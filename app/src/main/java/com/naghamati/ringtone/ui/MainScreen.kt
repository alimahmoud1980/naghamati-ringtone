package com.naghamati.ringtone.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naghamati.ringtone.audio.TimeFormatter
import com.naghamati.ringtone.model.AudioContainer
import com.naghamati.ringtone.model.AudioMetadata
import com.naghamati.ringtone.model.OutputFormat
import com.naghamati.ringtone.model.RingtoneTarget
import com.naghamati.ringtone.model.SavedRingtoneResult
import com.naghamati.ringtone.ui.components.AppIcons
import com.naghamati.ringtone.ui.components.TimeControlCard
import com.naghamati.ringtone.ui.components.WaveformEditor
import com.naghamati.ringtone.ui.theme.StudioColors
import java.util.Locale

@Composable
fun MainScreen(
    viewModel: MainViewModel,
    onPickAudio: () -> Unit,
    onOpenWriteSettings: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val isPlaying by viewModel.previewPlayer.isPlaying.collectAsState()
    val playheadMs by viewModel.previewPlayer.positionMs.collectAsState()

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioColors.Background)
                .systemBarsPadding()
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                TopHeader(
                    hasFile = state.metadata != null,
                    onPickAudio = onPickAudio
                )

                // Error banner
                AnimatedVisibility(visible = state.errorMessage != null) {
                    state.errorMessage?.let { msg ->
                        ErrorBanner(message = msg, onDismiss = viewModel::dismissError)
                    }
                }

                // Success banner
                AnimatedVisibility(visible = state.lastResult != null) {
                    state.lastResult?.let { res ->
                        SuccessCard(
                            result = res,
                            onApplyNow = viewModel::applyLastResultAsDefault,
                            onDismiss = viewModel::dismissResult
                        )
                    }
                }

                when {
                    state.isLoadingFile -> LoadingCard("جارٍ قراءة وتحليل الملف الصوتي...")
                    state.metadata == null -> EmptyStateCard(onPickAudio = onPickAudio)
                    else -> {
                        val meta = state.metadata!!

                        FileInfoCard(metadata = meta)

                        WaveformEditor(
                            waveform = state.waveform,
                            isLoading = state.isExtractingWaveform,
                            durationMs = meta.durationMs,
                            startMs = state.startMs,
                            endMs = state.endMs,
                            playheadMs = playheadMs,
                            fadeInMs = state.fadeInMs,
                            fadeOutMs = state.fadeOutMs,
                            onStartChange = viewModel::updateStartMs,
                            onEndChange = viewModel::updateEndMs,
                            onSeek = viewModel::seekPreview
                        )

                        PreviewTransportBar(
                            isPlaying = isPlaying,
                            loopEnabled = state.loopEnabled,
                            playheadMs = playheadMs,
                            startMs = state.startMs,
                            endMs = state.endMs,
                            onPlayPause = viewModel::togglePlayPause,
                            onStop = viewModel::stopPreview,
                            onToggleLoop = viewModel::toggleLoop
                        )

                        TimeControlCard(
                            startMs = state.startMs,
                            endMs = state.endMs,
                            durationMs = meta.durationMs,
                            playheadMs = playheadMs,
                            onStartChange = viewModel::updateStartMs,
                            onEndChange = viewModel::updateEndMs
                        )

                        FadeControlsCard(
                            fadeInMs = state.fadeInMs,
                            fadeOutMs = state.fadeOutMs,
                            maxFadeMs = (state.selectedDurationMs / 2L).coerceIn(500L, 5_000L),
                            outputFormat = state.outputFormat,
                            container = meta.container,
                            onFadeInChange = viewModel::updateFadeInMs,
                            onFadeOutChange = viewModel::updateFadeOutMs
                        )

                        ExportSettingsCard(
                            outputName = state.outputName,
                            outputFormat = state.outputFormat,
                            ringtoneTarget = state.ringtoneTarget,
                            hasFade = state.hasFade,
                            metadata = meta,
                            isExporting = state.isExporting,
                            exportProgress = state.exportProgress,
                            onNameChange = viewModel::updateOutputName,
                            onFormatSelect = viewModel::selectOutputFormat,
                            onTargetSelect = viewModel::selectRingtoneTarget,
                            onExportClick = viewModel::trimSaveAndApply
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }

            if (state.needsWriteSettingsPermission) {
                AlertDialog(
                    onDismissRequest = viewModel::dismissPermissionDialog,
                    containerColor = StudioColors.SurfaceElevated,
                    title = {
                        Text(
                            text = "إذن تعيين نغمة الرنين",
                            color = StudioColors.TextPrimary,
                            style = MaterialTheme.typography.titleMedium
                        )
                    },
                    text = {
                        Text(
                            text = "تم حفظ النغمة بنجاح في هاتفك! لتعيينها تلقائياً كنغمة افتراضية، اسمح للتطبيق بخيار «تعديل إعدادات النظام» ثم ارجع للتطبيق.",
                            color = StudioColors.TextSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                viewModel.dismissPermissionDialog()
                                onOpenWriteSettings()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = StudioColors.Primary)
                        ) {
                            Text("فتح الإعدادات", color = Color(0xFF042218), fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = viewModel::dismissPermissionDialog) {
                            Text("لاحقاً", color = StudioColors.TextSecondary)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun TopHeader(
    hasFile: Boolean,
    onPickAudio: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(StudioColors.Primary, Color(0xFF047857))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.Scissors,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column {
                Text(
                    text = "نغمتي",
                    style = MaterialTheme.typography.headlineSmall,
                    color = StudioColors.TextPrimary
                )
                Text(
                    text = "قص صوتي بدقة بدون فقدان الجودة",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioColors.TextSecondary
                )
            }
        }

        if (hasFile) {
            OutlinedButton(
                onClick = onPickAudio,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = StudioColors.TextPrimary)
            ) {
                Icon(
                    imageVector = AppIcons.FolderOpen,
                    contentDescription = null,
                    tint = StudioColors.Primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("تغيير", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun EmptyStateCard(onPickAudio: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(StudioColors.Surface)
            .border(1.dp, StudioColors.SurfaceOutline, RoundedCornerShape(24.dp))
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(StudioColors.PrimaryContainer)
                .border(1.dp, StudioColors.Primary.copy(alpha = 0.4f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.MusicNote,
                contentDescription = null,
                tint = StudioColors.Primary,
                modifier = Modifier.size(40.dp)
            )
        }

        Text(
            text = "اختر أغنية أو ملفاً صوتياً",
            style = MaterialTheme.typography.headlineSmall,
            color = StudioColors.TextPrimary,
            textAlign = TextAlign.Center
        )

        Text(
            text = "قص من الثانية والمللي ثانية التي تريدها مع الحفاظ على الجودة الأصلية 100% وتعيين المقطع مباشرة كنغمة رنين لأندرويد.",
            style = MaterialTheme.typography.bodyMedium,
            color = StudioColors.TextSecondary,
            textAlign = TextAlign.Center
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("MP3", "WAV", "M4A", "OGG", "FLAC").forEach { fmt ->
                Text(
                    text = fmt,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = StudioColors.WaveformActivePeak,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(StudioColors.PrimaryContainer)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Button(
            onClick = onPickAudio,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = StudioColors.Primary,
                contentColor = Color(0xFF042218)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Icon(
                imageVector = AppIcons.FolderOpen,
                contentDescription = null,
                tint = Color(0xFF042218),
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "اختيار ملف صوتي من الهاتف",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }

    // Feature highlights
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(StudioColors.Surface)
            .border(1.dp, StudioColors.SurfaceOutline, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FeatureItem(
            title = "قص مباشر بدون إعادة ترميز (Lossless)",
            subtitle = "نسخ إطارات MP3 وبيانات WAV وM4A كما هي للحفاظ على نفس الجودة الأصلية 100%."
        )
        FeatureItem(
            title = "دقة بالمللي ثانية + موجة صوتية تفاعلية",
            subtitle = "اسحب المقبضين مع التكبير أو اكتب البداية والنهاية بالثانية مثل 00:45.500."
        )
        FeatureItem(
            title = "معاينة بتكرار + تعيين مباشر للرنين",
            subtitle = "اسمع المقطع مكرراً مع تأثير Fade In/Out قبل حفظه وتعيينه كنغمة رنين أو إشعار أو منبه."
        )
    }
}

@Composable
private fun FeatureItem(title: String, subtitle: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = AppIcons.ShieldCheck,
            contentDescription = null,
            tint = StudioColors.Primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = StudioColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = StudioColors.TextSecondary
            )
        }
    }
}

@Composable
private fun LoadingCard(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(StudioColors.Surface)
            .border(1.dp, StudioColors.SurfaceOutline, RoundedCornerShape(18.dp))
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        CircularProgressIndicator(color = StudioColors.Primary)
        Text(text = text, color = StudioColors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun FileInfoCard(metadata: AudioMetadata) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioColors.Surface)
            .border(1.dp, StudioColors.SurfaceOutline, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.PrimaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.MusicNote,
                    contentDescription = null,
                    tint = StudioColors.Primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = metadata.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = StudioColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val specs = buildList {
                    add(metadata.container.displayNameAr)
                    if (metadata.sampleRate > 0) add("${metadata.sampleRate / 1000.0} kHz".replace(".0 ", " "))
                    if (metadata.bitrateKbps > 0) add("${metadata.bitrateKbps} kbps")
                    add(if (metadata.channelCount == 1) "Mono" else "Stereo")
                    add(TimeFormatter.formatFileSize(metadata.fileSizeBytes))
                }.joinToString(" • ")

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = specs,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = StudioColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = TimeFormatter.formatCompact(metadata.durationMs),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = StudioColors.TextPrimary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(StudioColors.SurfaceElevated)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Lossless capability badge
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (metadata.supportsDirectLossless) StudioColors.PrimaryContainer.copy(alpha = 0.7f)
                    else StudioColors.AccentSoft
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = AppIcons.ShieldCheck,
                contentDescription = null,
                tint = if (metadata.supportsDirectLossless) StudioColors.Primary else StudioColors.Accent,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = metadata.directLosslessNoteAr,
                fontSize = 11.5.sp,
                color = if (metadata.supportsDirectLossless) Color(0xFF6EE7B7) else Color(0xFFFCD34D)
            )
        }
    }
}

@Composable
private fun PreviewTransportBar(
    isPlaying: Boolean,
    loopEnabled: Boolean,
    playheadMs: Long,
    startMs: Long,
    endMs: Long,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    onToggleLoop: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioColors.Surface)
            .border(1.dp, StudioColors.SurfaceOutline, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(StudioColors.Primary)
                    .clickable(onClick = onPlayPause),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) AppIcons.Pause else AppIcons.Play,
                    contentDescription = if (isPlaying) "إيقاف مؤقت" else "تشغيل المقطع",
                    tint = Color(0xFF042218),
                    modifier = Modifier.size(24.dp)
                )
            }

            IconButton(
                onClick = onStop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(StudioColors.SurfaceElevated)
            ) {
                Icon(
                    imageVector = AppIcons.Stop,
                    contentDescription = "إيقاف",
                    tint = StudioColors.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "المؤشر الحالي",
                fontSize = 10.sp,
                color = StudioColors.TextSecondary
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = TimeFormatter.formatMillis(playheadMs),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = StudioColors.TextPrimary
                )
            }
        }

        // Loop toggle pill
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(if (loopEnabled) StudioColors.PrimaryContainer else StudioColors.SurfaceElevated)
                .border(
                    1.dp,
                    if (loopEnabled) StudioColors.Primary else StudioColors.SurfaceOutline,
                    RoundedCornerShape(12.dp)
                )
                .clickable(onClick = onToggleLoop)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = AppIcons.Loop,
                contentDescription = "تكرار المعاينة",
                tint = if (loopEnabled) StudioColors.Primary else StudioColors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = if (loopEnabled) "تكرار مفعّل" else "تكرار",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (loopEnabled) StudioColors.WaveformActivePeak else StudioColors.TextSecondary
            )
        }
    }
}

@Composable
private fun FadeControlsCard(
    fadeInMs: Long,
    fadeOutMs: Long,
    maxFadeMs: Long,
    outputFormat: OutputFormat,
    container: AudioContainer,
    onFadeInChange: (Long) -> Unit,
    onFadeOutChange: (Long) -> Unit
) {
    val safeMax = maxFadeMs.coerceAtLeast(500L).toFloat()
    val hasFade = fadeInMs > 0L || fadeOutMs > 0L

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(StudioColors.Surface)
            .border(1.dp, StudioColors.SurfaceOutline, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "التلاشي التدريجي للصوت (Fade)",
            style = MaterialTheme.typography.titleSmall,
            color = StudioColors.TextPrimary
        )

        FadeSliderRow(
            label = "دخول تدريجي (Fade In)",
            valueMs = fadeInMs,
            maxMs = safeMax,
            onChange = onFadeInChange
        )

        FadeSliderRow(
            label = "خروج تدريجي (Fade Out)",
            valueMs = fadeOutMs,
            maxMs = safeMax,
            onChange = onFadeOutChange
        )

        if (hasFade && outputFormat == OutputFormat.LOSSLESS_ORIGINAL && container != AudioContainer.WAV) {
            Text(
                text = "ملاحظة: تطبيق Fade يتطلب تعديل الصوت، لذا سيتم الحفظ بصيغة WAV غير مضغوطة (أو يمكنك اختيار M4A/AAC بالأسفل لحجم أصغر).",
                fontSize = 11.5.sp,
                color = Color(0xFFFCD34D),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.AccentSoft)
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            )
        }
    }
}

@Composable
private fun FadeSliderRow(
    label: String,
    valueMs: Long,
    maxMs: Float,
    onChange: (Long) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = MaterialTheme.typography.bodySmall, color = StudioColors.TextSecondary)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = String.format(Locale.US, "%.1f s", valueMs / 1000.0),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (valueMs > 0L) StudioColors.Accent else StudioColors.TextSecondary
                )
            }
        }
        Slider(
            value = valueMs.toFloat().coerceIn(0f, maxMs),
            onValueChange = { raw ->
                // Snap to 100ms increments for crisp control
                val snapped = ((raw / 100f).toInt() * 100L)
                onChange(snapped)
            },
            valueRange = 0f..maxMs,
            colors = SliderDefaults.colors(
                thumbColor = StudioColors.Accent,
                activeTrackColor = StudioColors.Accent,
                inactiveTrackColor = StudioColors.SurfaceElevated
            )
        )
    }
}

@Composable
private fun ExportSettingsCard(
    outputName: String,
    outputFormat: OutputFormat,
    ringtoneTarget: RingtoneTarget,
    hasFade: Boolean,
    metadata: AudioMetadata,
    isExporting: Boolean,
    exportProgress: Float,
    onNameChange: (String) -> Unit,
    onFormatSelect: (OutputFormat) -> Unit,
    onTargetSelect: (RingtoneTarget) -> Unit,
    onExportClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(StudioColors.Surface)
            .border(1.dp, StudioColors.SurfaceOutline, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "إعدادات الحفظ والتعيين",
            style = MaterialTheme.typography.titleSmall,
            color = StudioColors.TextPrimary
        )

        // Output filename
        OutlinedTextField(
            value = outputName,
            onValueChange = onNameChange,
            label = { Text("اسم النغمة") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = StudioColors.Primary,
                unfocusedBorderColor = StudioColors.SurfaceOutline,
                focusedLabelColor = StudioColors.Primary,
                unfocusedLabelColor = StudioColors.TextSecondary,
                focusedContainerColor = StudioColors.SurfaceElevated,
                unfocusedContainerColor = StudioColors.Background
            ),
            modifier = Modifier.fillMaxWidth()
        )

        // Format selection
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "جودة وصيغة الإخراج",
                style = MaterialTheme.typography.labelMedium,
                color = StudioColors.TextSecondary
            )
            OutputFormat.entries.forEach { fmt ->
                val selected = fmt == outputFormat
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) StudioColors.PrimaryContainer else StudioColors.Background)
                        .border(
                            1.dp,
                            if (selected) StudioColors.Primary else StudioColors.SurfaceOutline,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onFormatSelect(fmt) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (selected) 5.dp else 1.5.dp,
                                color = if (selected) StudioColors.Primary else StudioColors.TextSecondary,
                                shape = CircleShape
                            )
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = fmt.labelAr,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) StudioColors.WaveformActivePeak else StudioColors.TextPrimary
                        )
                        val desc = if (fmt == OutputFormat.LOSSLESS_ORIGINAL && hasFade && metadata.container != AudioContainer.WAV) {
                            "سيتحول تلقائياً إلى WAV بدون ضغط لتطبيق Fade"
                        } else {
                            fmt.descriptionAr
                        }
                        Text(
                            text = desc,
                            fontSize = 11.sp,
                            color = StudioColors.TextSecondary
                        )
                    }
                }
            }
        }

        // Target selection
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "تعيين المقطع كـ",
                style = MaterialTheme.typography.labelMedium,
                color = StudioColors.TextSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RingtoneTarget.entries.forEach { target ->
                    val selected = target == ringtoneTarget
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) StudioColors.Primary else StudioColors.SurfaceElevated)
                            .border(
                                1.dp,
                                if (selected) StudioColors.Primary else StudioColors.SurfaceOutline,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { onTargetSelect(target) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = target.shortLabelAr,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) Color(0xFF042218) else StudioColors.TextPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (isExporting) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                    progress = { exportProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = StudioColors.Primary,
                    trackColor = StudioColors.SurfaceElevated
                )
                Text(
                    text = "جارٍ القص والحفظ... ${(exportProgress * 100).toInt()}%",
                    fontSize = 12.sp,
                    color = StudioColors.TextSecondary,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        }

        Button(
            onClick = onExportClick,
            enabled = !isExporting,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = StudioColors.Primary,
                contentColor = Color(0xFF042218),
                disabledContainerColor = StudioColors.PrimaryDark.copy(alpha = 0.4f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Icon(
                imageVector = if (ringtoneTarget == RingtoneTarget.SAVE_ONLY) AppIcons.Scissors else AppIcons.Bell,
                contentDescription = null,
                tint = Color(0xFF042218),
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            val btnText = when (ringtoneTarget) {
                RingtoneTarget.RINGTONE -> "قص وتعيين كنغمة رنين"
                RingtoneTarget.NOTIFICATION -> "قص وتعيين كإشعار"
                RingtoneTarget.ALARM -> "قص وتعيين كمنبه"
                RingtoneTarget.SAVE_ONLY -> "قص وحفظ النغمة"
            }
            Text(text = btnText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(StudioColors.ErrorContainer)
            .border(1.dp, StudioColors.Error.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = message,
            color = Color(0xFFFECACA),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onDismiss) {
            Text("إغلاق", color = StudioColors.Error, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SuccessCard(
    result: SavedRingtoneResult,
    onApplyNow: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioColors.PrimaryContainer)
            .border(1.dp, StudioColors.Primary.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = AppIcons.CheckCircle,
                contentDescription = null,
                tint = StudioColors.WaveformActivePeak,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                val headline = when {
                    result.setAsDefault -> "تم حفظ وتعيين ${result.target.labelAr} بنجاح!"
                    else -> "تم حفظ النغمة بنجاح!"
                }
                Text(
                    text = headline,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = StudioColors.WaveformActivePeak
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = "${result.relativeLocation}/${result.displayName} • ${TimeFormatter.formatFileSize(result.fileSizeBytes)}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = StudioColors.TextPrimary.copy(alpha = 0.85f)
                    )
                }
            }
            TextButton(onClick = onDismiss) {
                Text("تم", color = StudioColors.WaveformActivePeak, fontWeight = FontWeight.Bold)
            }
        }

        result.noteAr?.let {
            Text(
                text = it,
                fontSize = 12.sp,
                color = StudioColors.TextPrimary.copy(alpha = 0.9f)
            )
        }

        if (!result.setAsDefault && result.target != RingtoneTarget.SAVE_ONLY) {
            OutlinedButton(
                onClick = onApplyNow,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = AppIcons.Bell,
                    contentDescription = null,
                    tint = StudioColors.WaveformActivePeak,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "تعيين كـ ${result.target.labelAr} الآن",
                    color = StudioColors.WaveformActivePeak,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
