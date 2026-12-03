package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.AiAdvisoryReport
import com.example.audio.model.MeterReading
import com.example.ui.theme.*
import kotlin.math.max
import kotlin.math.min

@Composable
fun StudioRackCard(
    modifier: Modifier = Modifier,
    accentBorder: Color = MaterialTheme.colorScheme.outline,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, accentBorder)
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                            MaterialTheme.colorScheme.surfaceVariant
                        )
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    badge: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (badge != null) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f))
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
fun StudioParameterSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    valueFormatter: (Float) -> String = { "${(it * 100).toInt()}%" },
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueFormatter(value),
                style = StudioMonoStyle,
                color = MaterialTheme.colorScheme.secondary
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.outline
            )
        )
    }
}

@Composable
fun SegmentedVuMeter(
    meters: MeterReading,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PEAK ${String.format("%.1f", meters.truePeakDb)} dBTP  •  RMS ${String.format("%.1f", meters.rmsLeftDb)} dB",
                style = StudioMonoStyle,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = if (meters.clippingDetected) StudioCrimson else StudioEmerald.copy(alpha = 0.2f)
            ) {
                Text(
                    text = if (meters.clippingDetected) "CLIP!" else "SAFE",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (meters.clippingDetected) Color.White else StudioEmerald,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        MeterBarRow("L", meters.peakLeftDb, meters.rmsLeftDb)
        MeterBarRow("R", meters.peakRightDb, meters.rmsRightDb)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "LUFS: ${String.format("%.1f", meters.lufsMomentary)}",
                style = StudioMonoStyle,
                color = StudioAmber
            )
            Text(
                text = "FLOOR: ${String.format("%.0f", meters.noiseFloorDb)} dB",
                style = StudioMonoStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "DR: ${String.format("%.1f", meters.dynamicRangeDb)} LU",
                style = StudioMonoStyle,
                color = StudioCyan
            )
        }
    }
}

@Composable
private fun MeterBarRow(channel: String, peakDb: Float, rmsDb: Float) {
    val peakNorm = ((peakDb + 60f) / 60f).coerceIn(0f, 1f)
    val rmsNorm = ((rmsDb + 60f) / 60f).coerceIn(0f, 1f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = channel,
            style = StudioMonoStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(14.dp)
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(14.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(StudioObsidian)
        ) {
            val segments = 28
            val gap = 3.dp.toPx()
            val segW = (size.width - gap * (segments - 1)) / segments
            val activeSegs = (peakNorm * segments).toInt()
            val rmsSegs = (rmsNorm * segments).toInt()
            for (i in 0 until segments) {
                val frac = i.toFloat() / segments
                val segColor = when {
                    frac > 0.88f -> StudioCrimson
                    frac > 0.68f -> StudioAmber
                    else -> StudioEmerald
                }
                val alpha = when {
                    i < rmsSegs -> 1f
                    i < activeSegs -> 0.55f
                    else -> 0.14f
                }
                drawRoundRect(
                    color = segColor.copy(alpha = alpha),
                    topLeft = Offset(i * (segW + gap), 1.dp.toPx()),
                    size = Size(segW, size.height - 2.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }
        }
    }
}

@Composable
fun WaveformCanvas(
    peaks: List<Float>,
    accentColor: Color = StudioCyan,
    fadeInFrac: Float = 0f,
    fadeOutFrac: Float = 0f,
    playheadFrac: Float = -1f,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(StudioObsidian)
            .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
    ) {
        val midY = size.height / 2f
        drawLine(
            color = StudioBorder.copy(alpha = 0.6f),
            start = Offset(0f, midY),
            end = Offset(size.width, midY),
            strokeWidth = 1.dp.toPx()
        )
        if (peaks.isNotEmpty()) {
            val barW = size.width / peaks.size.toFloat()
            peaks.forEachIndexed { idx, amp ->
                val frac = idx.toFloat() / peaks.size
                val fadeGain = when {
                    fadeInFrac > 0.01f && frac < fadeInFrac -> frac / fadeInFrac
                    fadeOutFrac > 0.01f && frac > (1f - fadeOutFrac) -> (1f - frac) / fadeOutFrac
                    else -> 1f
                }.coerceIn(0.15f, 1f)
                val h = max(3f, amp * fadeGain * (size.height * 0.86f))
                val x = idx * barW + barW * 0.25f
                drawRoundRect(
                    color = accentColor.copy(alpha = 0.88f),
                    topLeft = Offset(x, midY - h / 2f),
                    size = Size(max(2f, barW * 0.55f), h),
                    cornerRadius = CornerRadius(2f, 2f)
                )
            }
        }
        if (playheadFrac in 0f..1f) {
            val px = playheadFrac * size.width
            drawLine(
                color = StudioAmber,
                start = Offset(px, 0f),
                end = Offset(px, size.height),
                strokeWidth = 2.dp.toPx()
            )
        }
    }
}

@Composable
fun FftSpectrumCanvas(
    bands: List<Float>,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(110.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(StudioObsidian)
            .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
    ) {
        if (bands.isEmpty()) return@Canvas
        // Grid lines
        for (g in 1..3) {
            val gy = size.height * (g / 4f)
            drawLine(
                color = StudioBorder.copy(alpha = 0.35f),
                start = Offset(0f, gy),
                end = Offset(size.width, gy),
                strokeWidth = 1.dp.toPx()
            )
        }
        val barW = size.width / bands.size.toFloat()
        val linePath = Path()
        bands.forEachIndexed { idx, mag ->
            val clamped = mag.coerceIn(0.02f, 1f)
            val bh = clamped * (size.height - 10.dp.toPx())
            val x = idx * barW
            val y = size.height - bh
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(StudioAmber, StudioCyan.copy(alpha = 0.7f)),
                    startY = y,
                    endY = size.height
                ),
                topLeft = Offset(x + 1f, y),
                size = Size(max(2f, barW - 2f), bh)
            )
            if (idx == 0) linePath.moveTo(x + barW * 0.5f, y)
            else linePath.lineTo(x + barW * 0.5f, y)
        }
        drawPath(linePath, color = StudioAmber, style = Stroke(width = 1.6.dp.toPx()))
    }
}

@Composable
fun SpectrogramCanvas(
    frames: List<List<Float>>,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(100.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(StudioObsidian)
            .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
    ) {
        if (frames.isEmpty()) return@Canvas
        val cols = frames.size
        val rows = frames.first().size.coerceAtLeast(1)
        val cellW = size.width / cols
        val cellH = size.height / rows
        frames.forEachIndexed { c, bands ->
            bands.forEachIndexed { r, energy ->
                val invR = rows - 1 - r
                val color = when {
                    energy > 0.75f -> StudioAmber
                    energy > 0.45f -> StudioCyan
                    energy > 0.22f -> StudioViolet.copy(alpha = 0.7f)
                    else -> StudioCharcoal.copy(alpha = 0.45f)
                }
                drawRect(
                    color = color.copy(alpha = energy.coerceIn(0.15f, 1f)),
                    topLeft = Offset(c * cellW, invR * cellH),
                    size = Size(cellW + 0.5f, cellH + 0.5f)
                )
            }
        }
    }
}

@Composable
fun VectorscopeCanvas(
    points: List<Pair<Float, Float>>,
    phaseCorrelation: Float,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Canvas(
            modifier = Modifier
                .size(110.dp)
                .clip(CircleShape)
                .background(StudioObsidian)
                .border(1.dp, StudioBorder, CircleShape)
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val r = min(cx, cy) * 0.88f
            drawLine(StudioBorder.copy(alpha = 0.5f), Offset(cx - r, cy), Offset(cx + r, cy), 1f)
            drawLine(StudioBorder.copy(alpha = 0.5f), Offset(cx, cy - r), Offset(cx, cy + r), 1f)
            points.forEach { (l, rCh) ->
                val mid = (l + rCh) * 0.707f
                val side = (l - rCh) * 0.707f
                val px = (cx + side * r).coerceIn(4f, size.width - 4f)
                val py = (cy - mid * r).coerceIn(4f, size.height - 4f)
                drawCircle(StudioCyan.copy(alpha = 0.75f), radius = 2.2.dp.toPx(), center = Offset(px, py))
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("PHASE CORRELATION", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            Text(
                text = String.format("%+.2f", phaseCorrelation),
                style = MaterialTheme.typography.headlineMedium,
                color = if (phaseCorrelation >= 0.1f) StudioEmerald else StudioCrimson
            )
            LinearProgressIndicator(
                progress = { ((phaseCorrelation + 1f) * 0.5f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (phaseCorrelation >= 0.1f) StudioEmerald else StudioCrimson,
                trackColor = StudioObsidian
            )
            Text(
                text = if (phaseCorrelation >= 0.2f) "Mono-safe stereo image" else "Warning: phase cancellation risk",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
    }
}

@Composable
fun FirebaseAiNoticeBanner(report: AiAdvisoryReport) {
    StudioRackCard(accentBorder = StudioAmber.copy(alpha = 0.55f)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = "Sample AI Studio Advisory",
                tint = StudioAmber
            )
            Text(
                text = report.headline,
                style = MaterialTheme.typography.titleMedium,
                color = StudioAmber,
                fontWeight = FontWeight.Bold
            )
        }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = StudioAmberDim.copy(alpha = 0.7f)
        ) {
            Row(
                modifier = Modifier.padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = "Firebase notice",
                    tint = StudioAmber,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = report.firebaseNotice,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
            }
        }
        Text(
            text = report.detectedSourceSummary,
            style = StudioMonoStyle,
            color = StudioCyan
        )
        report.stepsApplied.forEach { step ->
            Text(
                text = "• $step",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
        report.recommendations.forEach { rec ->
            Text(
                text = "→ $rec",
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
        }
    }
}
