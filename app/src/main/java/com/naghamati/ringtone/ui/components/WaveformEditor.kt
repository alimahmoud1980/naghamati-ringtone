package com.naghamati.ringtone.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naghamati.ringtone.audio.TimeFormatter
import com.naghamati.ringtone.ui.theme.StudioColors
import kotlin.math.abs

private enum class DragTarget { NONE, START, END, PLAYHEAD }

@Composable
fun WaveformEditor(
    waveform: FloatArray,
    isLoading: Boolean,
    durationMs: Long,
    startMs: Long,
    endMs: Long,
    playheadMs: Long,
    fadeInMs: Long,
    fadeOutMs: Long,
    onStartChange: (Long) -> Unit,
    onEndChange: (Long) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var zoomFactor by remember { mutableFloatStateOf(1f) }
    var activeDrag by remember { mutableStateOf(DragTarget.NONE) }
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val handleHitPx = with(density) { 30.dp.toPx() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(StudioColors.Surface)
            .border(1.dp, StudioColors.SurfaceOutline, RoundedCornerShape(18.dp))
            .padding(12.dp)
    ) {
        // Header: title + active drag badge + zoom controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = AppIcons.Waveform,
                    contentDescription = null,
                    tint = StudioColors.Primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "الموجة الصوتية",
                    style = MaterialTheme.typography.titleSmall,
                    color = StudioColors.TextPrimary
                )
                if (activeDrag != DragTarget.NONE) {
                    val label = when (activeDrag) {
                        DragTarget.START -> "البداية: ${TimeFormatter.formatCompact(startMs)}"
                        DragTarget.END -> "النهاية: ${TimeFormatter.formatCompact(endMs)}"
                        DragTarget.PLAYHEAD -> TimeFormatter.formatCompact(playheadMs)
                        DragTarget.NONE -> ""
                    }
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = StudioColors.Accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(StudioColors.AccentSoft)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(
                    onClick = { zoomFactor = (zoomFactor / 1.5f).coerceAtLeast(1f) },
                    enabled = zoomFactor > 1.01f,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.ZoomOut,
                        contentDescription = "تصغير",
                        tint = if (zoomFactor > 1.01f) StudioColors.TextPrimary else StudioColors.TextSecondary.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "${String.format(java.util.Locale.US, "%.1f", zoomFactor)}x",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = StudioColors.TextSecondary
                )
                IconButton(
                    onClick = { zoomFactor = (zoomFactor * 1.5f).coerceAtMost(8f) },
                    enabled = zoomFactor < 7.99f,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.ZoomIn,
                        contentDescription = "تكبير",
                        tint = if (zoomFactor < 7.99f) StudioColors.TextPrimary else StudioColors.TextSecondary.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (isLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = StudioColors.Primary,
                trackColor = StudioColors.SurfaceElevated
            )
        }

        // Chronological time MUST run Left-to-Right even in Arabic RTL UI
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .height(152.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0A0F14))
                    .border(1.dp, StudioColors.SurfaceOutline.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            ) {
                val visibleWidth = maxWidth
                val canvasWidthDp = visibleWidth * zoomFactor
                val safeDuration = durationMs.coerceAtLeast(1L)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .horizontalScroll(scrollState, enabled = activeDrag == DragTarget.NONE && zoomFactor > 1.01f)
                ) {
                    Box(
                        modifier = Modifier
                            .width(canvasWidthDp)
                            .fillMaxHeight()
                            .pointerInput(durationMs, startMs, endMs, zoomFactor) {
                                detectTapGestures { offset ->
                                    if (size.width <= 0) return@detectTapGestures
                                    val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    val targetMs = (fraction * safeDuration).toLong()
                                    onSeek(targetMs)
                                }
                            }
                            .pointerInput(durationMs, startMs, endMs, zoomFactor) {
                                detectHorizontalDragGestures(
                                    onDragStart = { offset ->
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val startX = (startMs.toFloat() / safeDuration) * w
                                        val endX = (endMs.toFloat() / safeDuration) * w
                                        val dStart = abs(offset.x - startX)
                                        val dEnd = abs(offset.x - endX)

                                        activeDrag = when {
                                            dStart <= handleHitPx && dStart <= dEnd -> DragTarget.START
                                            dEnd <= handleHitPx -> DragTarget.END
                                            else -> DragTarget.PLAYHEAD
                                        }

                                        val ms = ((offset.x / w).coerceIn(0f, 1f) * safeDuration).toLong()
                                        when (activeDrag) {
                                            DragTarget.START -> onStartChange(ms)
                                            DragTarget.END -> onEndChange(ms)
                                            DragTarget.PLAYHEAD -> onSeek(ms)
                                            DragTarget.NONE -> Unit
                                        }
                                    },
                                    onDragEnd = { activeDrag = DragTarget.NONE },
                                    onDragCancel = { activeDrag = DragTarget.NONE },
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val ms = ((change.position.x / w).coerceIn(0f, 1f) * safeDuration).toLong()
                                        when (activeDrag) {
                                            DragTarget.START -> onStartChange(ms)
                                            DragTarget.END -> onEndChange(ms)
                                            DragTarget.PLAYHEAD -> onSeek(ms)
                                            DragTarget.NONE -> Unit
                                        }
                                    }
                                )
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val topPad = 14.dp.toPx()
                            val bottomPad = 20.dp.toPx()
                            val waveHeight = (h - topPad - bottomPad).coerceAtLeast(20f)
                            val centerY = topPad + waveHeight / 2f

                            val startFrac = (startMs.toFloat() / safeDuration).coerceIn(0f, 1f)
                            val endFrac = (endMs.toFloat() / safeDuration).coerceIn(startFrac, 1f)
                            val startX = startFrac * w
                            val endX = endFrac * w
                            val playX = (playheadMs.toFloat() / safeDuration).coerceIn(0f, 1f) * w

                            // Subtle center baseline
                            drawLine(
                                color = StudioColors.SurfaceOutline.copy(alpha = 0.55f),
                                start = Offset(0f, centerY),
                                end = Offset(w, centerY),
                                strokeWidth = 1.dp.toPx()
                            )

                            // Selected region highlight fill
                            drawRect(
                                color = StudioColors.Primary.copy(alpha = 0.13f),
                                topLeft = Offset(startX, topPad - 6.dp.toPx()),
                                size = Size((endX - startX).coerceAtLeast(0f), waveHeight + 12.dp.toPx())
                            )

                            // Waveform bars
                            val bars = if (waveform.isNotEmpty()) waveform else FloatArray(120) { 0.2f }
                            val count = bars.size
                            val step = w / count.toFloat()
                            val barWidth = (step * 0.62f).coerceAtLeast(1.8.dp.toPx())
                            val cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)

                            for (i in 0 until count) {
                                val cx = i * step + step / 2f
                                val amp = bars[i].coerceIn(0.05f, 1f)
                                val bh = amp * waveHeight * 0.92f
                                val inRange = cx in startX..endX
                                val barColor = when {
                                    inRange && amp > 0.72f -> StudioColors.WaveformActivePeak
                                    inRange -> StudioColors.WaveformActive
                                    else -> StudioColors.WaveformInactive
                                }
                                drawRoundRect(
                                    color = barColor,
                                    topLeft = Offset(cx - barWidth / 2f, centerY - bh / 2f),
                                    size = Size(barWidth, bh),
                                    cornerRadius = cornerRadius
                                )
                            }

                            // Dimmed overlays outside selection
                            if (startX > 0f) {
                                drawRect(
                                    color = Color(0x9905080B),
                                    topLeft = Offset(0f, 0f),
                                    size = Size(startX, h - bottomPad)
                                )
                            }
                            if (endX < w) {
                                drawRect(
                                    color = Color(0x9905080B),
                                    topLeft = Offset(endX, 0f),
                                    size = Size(w - endX, h - bottomPad)
                                )
                            }

                            // Fade In visual curve
                            if (fadeInMs > 0L && endX > startX) {
                                val fadeInWidth = ((fadeInMs.toFloat() / safeDuration) * w)
                                    .coerceAtMost(endX - startX)
                                val fadeInPath = Path().apply {
                                    moveTo(startX, topPad + waveHeight)
                                    lineTo(startX, topPad)
                                    lineTo(startX + fadeInWidth, topPad)
                                    close()
                                }
                                drawPath(fadeInPath, color = StudioColors.Accent.copy(alpha = 0.22f))
                                drawLine(
                                    color = StudioColors.Accent,
                                    start = Offset(startX, topPad + waveHeight),
                                    end = Offset(startX + fadeInWidth, topPad),
                                    strokeWidth = 2.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }

                            // Fade Out visual curve
                            if (fadeOutMs > 0L && endX > startX) {
                                val fadeOutWidth = ((fadeOutMs.toFloat() / safeDuration) * w)
                                    .coerceAtMost(endX - startX)
                                val fadeOutPath = Path().apply {
                                    moveTo(endX, topPad + waveHeight)
                                    lineTo(endX, topPad)
                                    lineTo(endX - fadeOutWidth, topPad)
                                    close()
                                }
                                drawPath(fadeOutPath, color = StudioColors.Accent.copy(alpha = 0.22f))
                                drawLine(
                                    color = StudioColors.Accent,
                                    start = Offset(endX - fadeOutWidth, topPad),
                                    end = Offset(endX, topPad + waveHeight),
                                    strokeWidth = 2.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }

                            // Selection top/bottom borders
                            drawLine(
                                color = StudioColors.Primary,
                                start = Offset(startX, topPad - 6.dp.toPx()),
                                end = Offset(endX, topPad - 6.dp.toPx()),
                                strokeWidth = 2.dp.toPx()
                            )
                            drawLine(
                                color = StudioColors.Primary,
                                start = Offset(startX, topPad + waveHeight + 6.dp.toPx()),
                                end = Offset(endX, topPad + waveHeight + 6.dp.toPx()),
                                strokeWidth = 2.dp.toPx()
                            )

                            // Playhead vertical line
                            drawLine(
                                color = Color.White,
                                start = Offset(playX, 0f),
                                end = Offset(playX, h - bottomPad),
                                strokeWidth = 1.8.dp.toPx()
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 4.dp.toPx(),
                                center = Offset(playX, 5.dp.toPx())
                            )

                            // Start handle (amber marker)
                            val handleColor = StudioColors.Accent
                            drawLine(
                                color = handleColor,
                                start = Offset(startX, topPad - 8.dp.toPx()),
                                end = Offset(startX, topPad + waveHeight + 8.dp.toPx()),
                                strokeWidth = 3.dp.toPx()
                            )
                            drawRoundRect(
                                color = handleColor,
                                topLeft = Offset((startX - 7.dp.toPx()).coerceAtLeast(0f), centerY - 18.dp.toPx()),
                                size = Size(14.dp.toPx(), 36.dp.toPx()),
                                cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                            )
                            drawRoundRect(
                                color = Color(0xFF1F1402),
                                topLeft = Offset((startX - 1.5.dp.toPx()).coerceAtLeast(2.dp.toPx()), centerY - 8.dp.toPx()),
                                size = Size(3.dp.toPx(), 16.dp.toPx()),
                                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                            )

                            // End handle (amber marker)
                            drawLine(
                                color = handleColor,
                                start = Offset(endX, topPad - 8.dp.toPx()),
                                end = Offset(endX, topPad + waveHeight + 8.dp.toPx()),
                                strokeWidth = 3.dp.toPx()
                            )
                            drawRoundRect(
                                color = handleColor,
                                topLeft = Offset((endX - 7.dp.toPx()).coerceAtMost(w - 14.dp.toPx()), centerY - 18.dp.toPx()),
                                size = Size(14.dp.toPx(), 36.dp.toPx()),
                                cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                            )
                            drawRoundRect(
                                color = Color(0xFF1F1402),
                                topLeft = Offset((endX - 1.5.dp.toPx()).coerceAtMost(w - 5.dp.toPx()), centerY - 8.dp.toPx()),
                                size = Size(3.dp.toPx(), 16.dp.toPx()),
                                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                            )

                            // Ruler baseline & tick marks
                            val rulerY = h - bottomPad + 4.dp.toPx()
                            drawLine(
                                color = StudioColors.SurfaceOutline,
                                start = Offset(0f, rulerY),
                                end = Offset(w, rulerY),
                                strokeWidth = 1.dp.toPx()
                            )
                            val majorTicks = (8 * zoomFactor.toInt()).coerceIn(4, 32)
                            for (t in 0..majorTicks) {
                                val tx = (t.toFloat() / majorTicks) * w
                                val tickH = if (t % 2 == 0) 7.dp.toPx() else 4.dp.toPx()
                                drawLine(
                                    color = StudioColors.TextSecondary.copy(alpha = 0.55f),
                                    start = Offset(tx, rulerY),
                                    end = Offset(tx, rulerY + tickH),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                        }

                        // Subtle timeline corner labels
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "00:00",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = StudioColors.TextSecondary
                            )
                            Text(
                                text = TimeFormatter.formatCompact(safeDuration / 2L),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = StudioColors.TextSecondary
                            )
                            Text(
                                text = TimeFormatter.formatCompact(safeDuration),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = StudioColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }

        // Helper caption
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(StudioColors.Accent)
                )
                Text(
                    text = "اسحب المقبضين لتحديد المقطع بدقة، أو اضغط على الموجة للقفز",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioColors.TextSecondary
                )
            }
        }
    }
}
