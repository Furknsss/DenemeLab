package com.denemelab.preview

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

object ExamDifficulty {
    val values = listOf("Kolay", "Kolay-Orta", "Orta", "Orta-Zor", "Zor")
    val colors = listOf(
        DlColors.ChartRamp[4],
        DlColors.ChartRamp[3],
        DlColors.ChartRamp[2],
        DlColors.ChartRamp[1],
        DlColors.ChartRamp[0]
    )

    fun index(text: String): Int = values.indexOf(text)
}

@Composable
fun DifficultyPicker(
    selected: String,
    onSelected: (String) -> Unit,
    reduceMotion: Boolean = false
) {
    val dl = LocalLegacyTones.current

    Column(Modifier.fillMaxWidth()) {
        Text(
            text = "Deneme zorluğu",
            color = dl.Ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = "Sana ne kadar zor geldi? Analizde öznel bağlam olarak gösterilir.",
            color = dl.Muted,
            fontSize = 11.sp
        )
        Spacer(Modifier.height(6.dp))
        DifficultyArc(selected, reduceMotion)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ExamDifficulty.values.forEach { label ->
                val active = selected == label
                DlPill(
                    label = label,
                    selected = active,
                    onClick = { onSelected(if (active) "Belirtilmedi" else label) }
                )
            }
        }
    }
}

@Composable
private fun DifficultyArc(selected: String, reduceMotion: Boolean) {
    val dl = LocalLegacyTones.current

    val level = ExamDifficulty.index(selected)
    val target = if (level >= 0) 180f + (level + 0.5f) * 36f else 270f
    val angle by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(if (reduceMotion) 0 else 520),
        label = "DifficultyPointer"
    )
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier
                .width(220.dp)
                .height(126.dp)
        ) {
            val bottom = size.height - 9.dp.toPx()
            val center = Offset(size.width / 2f, bottom)
            val radius = minOf(size.width / 2f - 12.dp.toPx(), bottom - 8.dp.toPx())
            val area = Size(radius * 2, radius * 2)
            val corner = Offset(center.x - radius, center.y - radius)
            val stroke = 14.dp.toPx()
            ExamDifficulty.colors.forEachIndexed { index, color ->
                drawArc(
                    color = color,
                    startAngle = 180f + index * 36f + 1.3f,
                    sweepAngle = 33.4f,
                    useCenter = false,
                    topLeft = corner,
                    size = area,
                    style = Stroke(stroke, cap = StrokeCap.Butt)
                )
            }
            val a = Math.toRadians(angle.toDouble())
            val pointer = Offset(
                center.x + cos(a).toFloat() * radius * 0.78f,
                center.y + sin(a).toFloat() * radius * 0.78f
            )
            drawLine(
                color = dl.Ink,
                start = center,
                end = pointer,
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(dl.Ink, 6.dp.toPx(), center)
            drawCircle(dl.OnInk, 2.dp.toPx(), center)
        }
        Text(
            text = if (level >= 0) selected else "Seçilmedi",
            color = dl.Ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(11.dp))
    }
}

@Composable
fun DifficultyMiniBadge(level: String) {
    val dl = LocalLegacyTones.current

    val index = ExamDifficulty.index(level)
    if (index < 0) return
    val dotColor = ExamDifficulty.colors[index]
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = dl.Subtle,
        border = BorderStroke(1.dp, dl.Border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(7.dp),
                color = dotColor,
                shape = CircleShape
            ) {}
            Spacer(Modifier.width(5.dp))
            Text(
                text = level,
                color = dl.Ink,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
