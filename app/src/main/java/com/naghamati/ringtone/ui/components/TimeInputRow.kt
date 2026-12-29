package com.naghamati.ringtone.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naghamati.ringtone.audio.TimeFormatter
import com.naghamati.ringtone.ui.theme.StudioColors

@Composable
fun TimeControlCard(
    startMs: Long,
    endMs: Long,
    durationMs: Long,
    playheadMs: Long,
    onStartChange: (Long) -> Unit,
    onEndChange: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedDurationMs = (endMs - startMs).coerceAtLeast(0L)
    val useHours = durationMs >= 3_600_000L

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(StudioColors.Surface)
            .border(1.dp, StudioColors.SurfaceOutline, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "التحديد الدقيق بالثانية",
                style = MaterialTheme.typography.titleSmall,
                color = StudioColors.TextPrimary
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioColors.PrimaryContainer)
                        .border(1.dp, StudioColors.Primary.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = TimeFormatter.formatMillis(selectedDurationMs, forceHours = useHours),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = StudioColors.WaveformActivePeak
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PrecisionTimeField(
                label = "البداية (من)",
                valueMs = startMs,
                forceHours = useHours,
                onCommit = onStartChange,
                onNudge = { delta -> onStartChange((startMs + delta).coerceIn(0L, durationMs)) },
                onSetFromPlayhead = { onStartChange(playheadMs) },
                modifier = Modifier.weight(1f)
            )
            PrecisionTimeField(
                label = "النهاية (إلى)",
                valueMs = endMs,
                forceHours = useHours,
                onCommit = onEndChange,
                onNudge = { delta -> onEndChange((endMs + delta).coerceIn(0L, durationMs)) },
                onSetFromPlayhead = { onEndChange(playheadMs) },
                modifier = Modifier.weight(1f)
            )
        }

        Text(
            text = "يمكنك الكتابة مباشرة مثل 00:45.500 أو كتابة الثواني فقط مثل 45.5",
            style = MaterialTheme.typography.bodySmall,
            color = StudioColors.TextSecondary
        )
    }
}

@Composable
private fun PrecisionTimeField(
    label: String,
    valueMs: Long,
    forceHours: Boolean,
    onCommit: (Long) -> Unit,
    onNudge: (Long) -> Unit,
    onSetFromPlayhead: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    var text by remember { mutableStateOf(TimeFormatter.formatMillis(valueMs, forceHours)) }
    var isFocused by remember { mutableStateOf(false) }
    var hasError by remember { mutableStateOf(false) }

    LaunchedEffect(valueMs, isFocused) {
        if (!isFocused) {
            text = TimeFormatter.formatMillis(valueMs, forceHours)
            hasError = false
        }
    }

    fun tryCommit() {
        val parsed = TimeFormatter.parseToMillis(text)
        if (parsed != null) {
            hasError = false
            onCommit(parsed)
        } else {
            hasError = true
            text = TimeFormatter.formatMillis(valueMs, forceHours)
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = StudioColors.TextSecondary
            )
            Text(
                text = "عند المؤشر",
                fontSize = 11.sp,
                color = StudioColors.Accent,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onSetFromPlayhead() }
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    val parsed = TimeFormatter.parseToMillis(it)
                    hasError = it.isNotBlank() && parsed == null
                },
                singleLine = true,
                isError = hasError,
                textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = StudioColors.TextPrimary,
                    textAlign = TextAlign.Center
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        tryCommit()
                        focusManager.clearFocus()
                    }
                ),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = StudioColors.Primary,
                    unfocusedBorderColor = StudioColors.SurfaceOutline,
                    focusedContainerColor = StudioColors.SurfaceElevated,
                    unfocusedContainerColor = StudioColors.Background,
                    errorBorderColor = StudioColors.Error,
                    cursorColor = StudioColors.Primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { state ->
                        if (isFocused && !state.isFocused) {
                            tryCommit()
                        }
                        isFocused = state.isFocused
                    }
            )
        }

        Spacer(modifier = Modifier.height(0.dp))

        // Fine-tune nudge pills (LTR so - is left, + is right)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                NudgeChip("-1s", Modifier.weight(1f)) { onNudge(-1_000L) }
                NudgeChip("-.1", Modifier.weight(1f)) { onNudge(-100L) }
                NudgeChip("+.1", Modifier.weight(1f)) { onNudge(100L) }
                NudgeChip("+1s", Modifier.weight(1f)) { onNudge(1_000L) }
            }
        }
    }
}

@Composable
private fun NudgeChip(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(StudioColors.SurfaceElevated)
            .border(1.dp, StudioColors.SurfaceOutline, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            color = StudioColors.TextPrimary
        )
    }
}
