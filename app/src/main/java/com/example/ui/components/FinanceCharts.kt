package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.CategoryBreakdown
import com.example.data.MonthlyFlowPoint
import com.example.data.SavingsCurvePoint
import com.example.data.formatMoneyCompact
import com.example.ui.theme.ExpenseCoral
import com.example.ui.theme.IncomeGreen
import com.example.ui.theme.VaultGold
import com.example.ui.theme.WarningAmber

@Composable
fun CategoryDonutChart(
    items: List<CategoryBreakdown>,
    totalExpense: Double,
    currency: String,
    modifier: Modifier = Modifier
) {
    val animationProgress = remember(items) { Animatable(0f) }
    LaunchedEffect(items) {
        animationProgress.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
    }

    val activeItems = remember(items) { items.filter { it.total > 0.0 }.take(6) }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Box(
            modifier = Modifier.size(144.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 20.dp.toPx()
                val pad = strokeWidth / 2f + 2.dp.toPx()
                val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
                val topLeft = Offset(pad, pad)

                // Background ring
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )

                if (totalExpense > 0.0 && activeItems.isNotEmpty()) {
                    var startAngle = -90f
                    val gapDegrees = if (activeItems.size > 1) 4f else 0f
                    activeItems.forEach { item ->
                        val rawSweep = (item.total / totalExpense).toFloat() * 360f
                        val sweep = ((rawSweep - gapDegrees).coerceAtLeast(1.5f)) * animationProgress.value
                        drawArc(
                            color = item.category.color,
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                        )
                        startAngle += rawSweep
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "TOTAL",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formatMoneyCompact(totalExpense, currency),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (activeItems.isEmpty()) {
                Text(
                    text = "Aucune dépense ce mois-ci",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                activeItems.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(item.category.color)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = item.category.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${item.percentage.toInt()} %",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = when {
                                item.isExceeded -> ExpenseCoral
                                item.isWarning -> WarningAmber
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MonthlyFlowBarChart(
    points: List<MonthlyFlowPoint>,
    currency: String,
    modifier: Modifier = Modifier
) {
    val progress = remember(points) { Animatable(0f) }
    LaunchedEffect(points) {
        progress.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
    }

    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val maxValue = remember(points) {
        points.maxOfOrNull { maxOf(it.income, it.expense) }?.coerceAtLeast(100.0) ?: 100.0
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 12.dp)
        ) {
            ChartLegendDot(color = IncomeGreen, label = "Revenus")
            ChartLegendDot(color = ExpenseCoral, label = "Dépenses")
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
        ) {
            val topPad = 14.dp.toPx()
            val bottomPad = 6.dp.toPx()
            val chartHeight = size.height - topPad - bottomPad
            val stepCount = 3
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))

            for (i in 0..stepCount) {
                val y = topPad + chartHeight * (i / stepCount.toFloat())
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = if (i < stepCount) dashEffect else null
                )
            }

            if (points.isEmpty()) return@Canvas
            val groupWidth = size.width / points.size
            val barWidth = (groupWidth * 0.24f).coerceIn(10.dp.toPx(), 24.dp.toPx())
            val gap = 6.dp.toPx()

            points.forEachIndexed { idx, p ->
                val centerX = groupWidth * idx + groupWidth / 2f
                val incomeH = ((p.income / maxValue).toFloat().coerceIn(0f, 1f)) * chartHeight * progress.value
                val expenseH = ((p.expense / maxValue).toFloat().coerceIn(0f, 1f)) * chartHeight * progress.value

                drawRoundRect(
                    color = IncomeGreen,
                    topLeft = Offset(centerX - barWidth - gap / 2f, topPad + chartHeight - incomeH),
                    size = Size(barWidth, incomeH.coerceAtLeast(3.dp.toPx())),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
                drawRoundRect(
                    color = ExpenseCoral,
                    topLeft = Offset(centerX + gap / 2f, topPad + chartHeight - expenseH),
                    size = Size(barWidth, expenseH.coerceAtLeast(3.dp.toPx())),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            points.forEach { p ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = p.monthLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = (if (p.netSavings >= 0) "+" else "") + formatMoneyCompact(p.netSavings, currency),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (p.netSavings >= 0) IncomeGreen else ExpenseCoral,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun SavingsAreaChart(
    points: List<SavingsCurvePoint>,
    currency: String,
    accentColor: Color = IncomeGreen,
    modifier: Modifier = Modifier
) {
    val progress = remember(points) { Animatable(0f) }
    LaunchedEffect(points) {
        progress.animateTo(1f, tween(800, easing = FastOutSlowInEasing))
    }

    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val dotCenter = MaterialTheme.colorScheme.surface

    val minVal = remember(points) { points.minOfOrNull { it.cumulativeSavings }?.coerceAtMost(0.0) ?: 0.0 }
    val maxVal = remember(points) { points.maxOfOrNull { it.cumulativeSavings }?.coerceAtLeast(100.0) ?: 100.0 }
    val range = (maxVal - minVal).coerceAtLeast(100.0)

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
        ) {
            val hPad = 14.dp.toPx()
            val topPad = 16.dp.toPx()
            val bottomPad = 12.dp.toPx()
            val drawW = size.width - hPad * 2f
            val drawH = size.height - topPad - bottomPad

            // Soft horizontal grid
            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 8f))
            for (i in 0..2) {
                val gy = topPad + drawH * (i / 2f)
                drawLine(gridColor, Offset(hPad, gy), Offset(size.width - hPad, gy), 1.dp.toPx(), pathEffect = dash)
            }

            if (points.size < 2) return@Canvas

            val coords = points.mapIndexed { idx, p ->
                val x = hPad + drawW * (idx.toFloat() / (points.size - 1))
                val norm = ((p.cumulativeSavings - minVal) / range).toFloat().coerceIn(0f, 1f)
                val y = topPad + drawH * (1f - norm * progress.value)
                Offset(x, y)
            }

            val linePath = Path().apply {
                moveTo(coords.first().x, coords.first().y)
                for (i in 1 until coords.size) {
                    val prev = coords[i - 1]
                    val curr = coords[i]
                    val midX = (prev.x + curr.x) / 2f
                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                }
            }

            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(coords.last().x, topPad + drawH)
                lineTo(coords.first().x, topPad + drawH)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(accentColor.copy(alpha = 0.28f), accentColor.copy(alpha = 0.0f)),
                    startY = topPad,
                    endY = topPad + drawH
                )
            )
            drawPath(
                path = linePath,
                color = accentColor,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )

            coords.forEachIndexed { idx, pt ->
                drawCircle(
                    color = accentColor,
                    radius = if (idx == coords.lastIndex) 6.dp.toPx() else 4.5.dp.toPx(),
                    center = pt
                )
                drawCircle(
                    color = dotCenter,
                    radius = if (idx == coords.lastIndex) 3.dp.toPx() else 2.2.dp.toPx(),
                    center = pt
                )
            }
        }

        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            points.forEach { p ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = p.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatMoneyCompact(p.cumulativeSavings, currency),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun ProgressRing(
    progress: Float,
    color: Color,
    size: Dp = 56.dp,
    strokeWidth: Dp = 6.dp,
    centerContent: @Composable () -> Unit
) {
    val clamped = progress.coerceIn(0f, 1f)
    val animated = remember { Animatable(0f) }
    LaunchedEffect(clamped) {
        animated.animateTo(clamped, tween(650, easing = FastOutSlowInEasing))
    }
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * animated.value,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        centerContent()
    }
}

@Composable
private fun ChartLegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun VaultSparkline(
    values: List<Double>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas
        val min = values.minOrNull() ?: 0.0
        val max = values.maxOrNull()?.coerceAtLeast(min + 1.0) ?: 1.0
        val range = max - min
        val pts = values.mapIndexed { idx, v ->
            Offset(
                x = size.width * (idx.toFloat() / (values.size - 1)),
                y = size.height * (1f - ((v - min) / range).toFloat())
            )
        }
        val path = Path().apply {
            moveTo(pts.first().x, pts.first().y)
            for (i in 1 until pts.size) {
                val prev = pts[i - 1]
                val curr = pts[i]
                cubicTo((prev.x + curr.x) / 2f, prev.y, (prev.x + curr.x) / 2f, curr.y, curr.x, curr.y)
            }
        }
        drawPath(path, VaultGold, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(VaultGold, radius = 3.5.dp.toPx(), center = pts.last())
    }
}
