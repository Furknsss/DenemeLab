package com.denemelab.preview

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Central monochrome premium design system for DenemeLab.
 * High-contrast monochrome hierarchy (#111111 ink on #F8F8F8/#FFFFFF surfaces)
 * paired with restrained semantic accents for delta/status badges.
 */
object DlColors {
    val Ink = Color(0xFF111111)
    val InkSoft = Color(0xFF2C2C2C)
    val Body = Color(0xFF4A4A4A)
    val Muted = Color(0xFF737373)
    val Canvas = Color(0xFFF3F5F8)
    val Accent = Color(0xFF0067D5)
    val Surface = Color(0xFFFFFFFF)
    val Subtle = Color(0xFFF0F3F7)
    val Border = Color(0xFFE2E7EF)
    val Track = Color(0xFFDCDCDC)
    val ChartRamp = listOf(
        Color(0xFF111111),
        Color(0xFF3D3D3D),
        Color(0xFF6B6B6B),
        Color(0xFF999999),
        Color(0xFFC4C4C4)
    )
    val Positive = Color(0xFF167447)
    val PositiveTint = Color(0xFFECFDF3)
    val Negative = Color(0xFFB92442)
    val NegativeTint = Color(0xFFFEF2F2)
    val Warning = Color(0xFF925900)
    val WarningTint = Color(0xFFFFFBEB)
}

@Composable
fun DlCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val dl = LocalLegacyTones.current

    val shape = RoundedCornerShape(22.dp)
    val border = BorderStroke(1.dp, dl.Border)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = dl.Surface,
            border = border
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                content = content
            )
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = dl.Surface,
            border = border
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                content = content
            )
        }
    }
}

@Composable
fun DlHeroCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    val border = BorderStroke(1.dp, Color(0xFF2B2B2B))
    val gradient = Brush.verticalGradient(listOf(DlColors.Ink, DlColors.InkSoft))
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = DlColors.Ink,
            contentColor = Color.White,
            border = border
        ) {
            Column(
                modifier = Modifier
                    .background(gradient)
                    .padding(contentPadding),
                content = content
            )
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = DlColors.Ink,
            contentColor = Color.White,
            border = border
        ) {
            Column(
                modifier = Modifier
                    .background(gradient)
                    .padding(contentPadding),
                content = content
            )
        }
    }
}

@Composable
fun DlSectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val dl = LocalLegacyTones.current

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = dl.Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = dl.Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
fun DlPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val dl = LocalLegacyTones.current

    val containerColor = if (selected) dl.Accent else dl.Subtle
    val contentColor = if (selected) dl.OnInk else dl.Body
    val border = if (selected) null else BorderStroke(1.dp, dl.Border)
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        border = border
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = contentColor
                )
            }
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun DlBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = LocalLegacyTones.current.Subtle,
    contentColor: Color = LocalLegacyTones.current.Ink,
    icon: ImageVector? = null
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = contentColor
                )
            }
            Text(
                text = text,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun DlEmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val dl = LocalLegacyTones.current

    DlCard(modifier = modifier.fillMaxWidth()) {
        if (icon != null) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = CircleShape,
                color = dl.Subtle,
                border = BorderStroke(1.dp, dl.Border)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = dl.Ink
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        Text(
            text = title,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = dl.Ink
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = message,
            fontSize = 13.sp,
            color = dl.Muted,
            lineHeight = 18.sp
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(modifier = Modifier.height(14.dp))
            DlPrimaryButton(
                text = actionLabel,
                onClick = onAction
            )
        }
    }
}

@Composable
fun DlPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val dl = LocalLegacyTones.current

    Button(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = dl.Ink,
            contentColor = dl.OnInk,
            disabledContainerColor = dl.Track,
            disabledContentColor = dl.Muted
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun DlSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val dl = LocalLegacyTones.current

    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, if (enabled) dl.Border else dl.Track),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = dl.Subtle,
            contentColor = dl.Ink,
            disabledContainerColor = dl.Subtle,
            disabledContentColor = dl.Muted
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

data class DlTrendPoint(
    val value: Double,
    val label: String,
    val subtitle: String = "",
    val badge: String = ""
)

@Composable
fun DlInteractiveTrendChart(
    points: List<DlTrendPoint>,
    modifier: Modifier = Modifier,
    height: Dp = 190.dp,
    reduceMotion: Boolean = false,
    valueFormatter: (Double) -> String = { LocalData.net(it) },
    valueUnit: String = "net"
) {
    val dl = LocalLegacyTones.current

    val validPoints = remember(points) { points.filter { it.value.isFinite() } }
    if (validPoints.size < 2) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(height),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Gelişim grafiği için en az 2 deneme gerekiyor.",
                fontSize = 12.sp,
                color = dl.Muted
            )
        }
        return
    }

    var selectedIndex by remember(validPoints) { mutableStateOf<Int?>(null) }
    var revealed by remember(validPoints, reduceMotion) { mutableStateOf(reduceMotion) }
    LaunchedEffect(validPoints, reduceMotion) {
        revealed = true
    }
    val progress by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 1f, stiffness = 100f),
        label = "dlTrendReveal"
    )

    val rawMin = validPoints.minOf { it.value }
    val rawMax = validPoints.maxOf { it.value }
    val spread = (rawMax - rawMin).coerceAtLeast(1.0)
    val pad = (spread * 0.14).coerceAtLeast(1.0)
    val minTick = floor(rawMin - pad)
    val maxTick = ceil(rawMax + pad)
    val midTick = (minTick + maxTick) / 2.0
    val range = (maxTick - minTick).coerceAtLeast(1.0)

    val minIdx = remember(validPoints) { validPoints.indices.minByOrNull { validPoints[it].value } ?: 0 }
    val maxIdx = remember(validPoints) { validPoints.indices.maxByOrNull { validPoints[it].value } ?: validPoints.lastIndex }

    val textMeasurer = rememberTextMeasurer()
    val axisStyle = remember { TextStyle(fontSize = 10.sp, color = dl.Muted, fontWeight = FontWeight.Medium) }
    val pointLabelStyle = remember { TextStyle(fontSize = 10.sp, color = dl.Muted, fontWeight = FontWeight.Medium) }
    val selectedPointStyle = remember { TextStyle(fontSize = 10.sp, color = dl.Accent, fontWeight = FontWeight.Bold) }

    val accessibilityText = remember(validPoints, valueUnit) {
        validPoints.joinToString(", ") { "${it.label}: ${valueFormatter(it.value)} $valueUnit" }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Gelişim grafiği: $accessibilityText" }
    ) {
        val active = selectedIndex?.let { validPoints.getOrNull(it) }
        Box(Modifier.fillMaxWidth().height(58.dp)) {
        if (active != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = dl.Accent,
                contentColor = dl.OnInk
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${active.label} • ${valueFormatter(active.value)} $valueUnit",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = dl.OnInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (active.subtitle.isNotBlank()) {
                            Text(
                                text = active.subtitle,
                                fontSize = 11.sp,
                                color = dl.OnInk.copy(alpha=.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (active.badge.isNotBlank()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        DlBadge(
                            text = active.badge,
                            containerColor = Color(0xFF2C2C2C),
                            contentColor = Color.White
                        )
                    }
                }
            }
        } else {
            Text(
                text = "Grafiğe dokun veya parmağını yatay kaydır",
                fontSize = 10.sp,
                color = dl.Muted,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }

        }

        Spacer(modifier = Modifier.height(6.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .pointerInput(validPoints) {
                    detectTapGestures { tap ->
                        val leftPx = 38.dp.toPx()
                        val rightPad = 14.dp.toPx()
                        val plotWidth = (size.width - leftPx - rightPad).coerceAtLeast(1f)
                        val stepX = plotWidth / (validPoints.size - 1).coerceAtLeast(1)
                        val nearest = validPoints.indices.minByOrNull { idx ->
                            val px = leftPx + idx * stepX
                            abs(tap.x - px)
                        }
                        selectedIndex = if (nearest == selectedIndex) null else nearest
                    }
                }
                .pointerInput(validPoints) {
                    fun selectAt(x: Float) {
                        val left = 38.dp.toPx()
                        val width = (size.width - left - 14.dp.toPx()).coerceAtLeast(1f)
                        selectedIndex = (((x - left) / width) * validPoints.lastIndex)
                            .roundToInt().coerceIn(0, validPoints.lastIndex)
                    }
                    detectHorizontalDragGestures(onDragStart = { selectAt(it.x) }) { change, _ ->
                        selectAt(change.position.x)
                    }
                }
        ) {
            val leftPx = 38.dp.toPx()
            val rightPad = 14.dp.toPx()
            val topPad = 20.dp.toPx()
            val bottomPad = 12.dp.toPx()
            val plotLeft = leftPx
            val plotRight = (size.width - rightPad).coerceAtLeast(plotLeft + 1f)
            val plotTop = topPad
            val plotBottom = (size.height - bottomPad).coerceAtLeast(plotTop + 1f)
            val plotWidth = plotRight - plotLeft
            val plotHeight = plotBottom - plotTop

            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()), 0f)
            val ticks = listOf(maxTick, midTick, minTick)
            ticks.forEach { tickValue ->
                val norm = ((tickValue - minTick) / range).toFloat().coerceIn(0f, 1f)
                val y = plotBottom - norm * plotHeight
                drawLine(
                    color = dl.Border,
                    start = Offset(plotLeft, y),
                    end = Offset(plotRight, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dashEffect
                )
                val tickLabel = if (tickValue % 1.0 == 0.0) tickValue.roundToInt().toString() else String.format("%.1f", tickValue)
                val measured = textMeasurer.measure(tickLabel, style = axisStyle)
                val labelX = (plotLeft - 6.dp.toPx() - measured.size.width).coerceAtLeast(0f)
                val labelY = (y - measured.size.height / 2f).coerceIn(0f, (size.height - measured.size.height).coerceAtLeast(0f))
                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(labelX, labelY)
                )
            }

            val stepX = plotWidth / (validPoints.size - 1).coerceAtLeast(1)
            val coords = validPoints.mapIndexed { idx, pt ->
                val x = plotLeft + idx * stepX
                val norm = ((pt.value - minTick) / range).toFloat().coerceIn(0f, 1f)
                val targetY = plotBottom - norm * plotHeight
                val animY = plotBottom - (plotBottom - targetY) * progress.coerceIn(0f, 1f)
                Offset(x, animY)
            }

            val areaPath = Path().apply {
                moveTo(coords.first().x, plotBottom)
                coords.forEach { lineTo(it.x, it.y) }
                lineTo(coords.last().x, plotBottom)
                close()
            }
            drawPath(
                path = areaPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        dl.Accent.copy(alpha = 0.14f * progress),
                        Color.Transparent
                    ),
                    startY = plotTop,
                    endY = plotBottom
                )
            )

            val linePath = Path().apply {
                moveTo(coords.first().x, coords.first().y)
                for (i in 1 until coords.size) {
                    lineTo(coords[i].x, coords[i].y)
                }
            }
            drawPath(
                path = linePath,
                color = dl.Accent,
                style = Stroke(
                    width = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            selectedIndex?.let { sel ->
                coords.getOrNull(sel)?.let { c ->
                    drawLine(
                        color = dl.Accent.copy(alpha = 0.25f),
                        start = Offset(c.x, plotTop),
                        end = Offset(c.x, plotBottom),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = dashEffect
                    )
                }
            }

            val labelIndices = if (validPoints.size <= 7) {
                validPoints.indices.toSet()
            } else {
                setOfNotNull(0, validPoints.lastIndex, minIdx, maxIdx, selectedIndex)
            }

            coords.forEachIndexed { idx, c ->
                val isSelected = idx == selectedIndex
                if (isSelected) {
                    drawCircle(
                        color = dl.Accent.copy(alpha = 0.14f),
                        radius = 9.dp.toPx(),
                        center = c
                    )
                    drawCircle(
                        color = dl.Accent,
                        radius = 5.dp.toPx(),
                        center = c
                    )
                } else {
                    drawCircle(
                        color = dl.Accent,
                        radius = 4.dp.toPx(),
                        center = c
                    )
                    drawCircle(
                        color = dl.OnInk,
                        radius = 2.dp.toPx(),
                        center = c
                    )
                }

                if (idx in labelIndices) {
                    val valueText = valueFormatter(validPoints[idx].value)
                    val measured = textMeasurer.measure(
                        text = valueText,
                        style = if (isSelected) selectedPointStyle else pointLabelStyle
                    )
                    val tx = (c.x - measured.size.width / 2f)
                        .coerceIn(plotLeft, (plotRight - measured.size.width).coerceAtLeast(plotLeft))
                    val ty = (c.y - measured.size.height - 6.dp.toPx())
                        .coerceIn(0f, (plotBottom - measured.size.height).coerceAtLeast(0f))
                    drawText(
                        textLayoutResult = measured,
                        topLeft = Offset(tx, ty)
                    )
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { selectedIndex = ((selectedIndex ?: 1) - 1).coerceAtLeast(0) },
                enabled = selectedIndex != 0) { Text("Önceki", fontSize = 11.sp) }
            TextButton(onClick = { selectedIndex = ((selectedIndex ?: -1) + 1).coerceAtMost(validPoints.lastIndex) },
                enabled = selectedIndex != validPoints.lastIndex) { Text("Sonraki", fontSize = 11.sp) }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 38.dp, end = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = validPoints.first().label,
                fontSize = 10.sp,
                color = dl.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = validPoints.last().label,
                fontSize = 10.sp,
                color = dl.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
