package com.pricesniper.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pricesniper.app.data.model.OrderStatus
import com.pricesniper.app.data.model.Store
import com.pricesniper.app.ui.theme.SniperColors
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val inrFormatter = NumberFormat.getNumberInstance(Locale("en", "IN")).apply {
    maximumFractionDigits = 0
}

fun formatRupees(amount: Double): String {
    return if (amount <= 0.0) "—" else "₹${inrFormatter.format(amount)}"
}

fun formatRelativeTime(timestamp: Long): String {
    if (timestamp <= 0L) return "Never checked"
    val diffMs = (System.currentTimeMillis() - timestamp).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = mins / 60L
    return when {
        mins < 1 -> "Just now"
        mins < 60 -> "${mins}m ago"
        hours < 24 -> "${hours}h ago"
        else -> SimpleDateFormat("dd MMM, hh:mm a", Locale("en", "IN")).format(Date(timestamp))
    }
}

fun formatExactTimestamp(timestamp: Long): String {
    return SimpleDateFormat("dd MMM, hh:mm:ss a", Locale("en", "IN")).format(Date(timestamp))
}

@Composable
fun SniperCard(
    modifier: Modifier = Modifier,
    borderColor: Color = SniperColors.Border,
    containerColor: Color = SniperColors.Surface,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        content = content
    )
}

@Composable
fun StoreBadge(
    store: Store,
    modifier: Modifier = Modifier
) {
    val accent = Color(store.brandColorHex)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(accent.copy(alpha = 0.16f))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = store.displayName,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(backgroundColor)
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

fun statusColors(status: OrderStatus): Pair<Color, Color> = when (status) {
    OrderStatus.SUCCESS, OrderStatus.PRICE_DROP -> SniperColors.Emerald to SniperColors.EmeraldContainer
    OrderStatus.PAUSED_CAPTCHA -> SniperColors.Amber to SniperColors.AmberContainer
    OrderStatus.CANCELLED_BY_USER -> SniperColors.TextSecondary to SniperColors.SurfaceElevated
    OrderStatus.FAILED, OrderStatus.CAP_REACHED, OrderStatus.OUT_OF_STOCK ->
        SniperColors.Crimson to SniperColors.CrimsonContainer
}

@Composable
fun PriceSparkline(
    prices: List<Double>,
    targetPrice: Double,
    modifier: Modifier = Modifier
) {
    if (prices.isEmpty()) return
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(SniperColors.Background)
            .padding(horizontal = 8.dp, vertical = 10.dp)
    ) {
        val allValues = prices + targetPrice
        val minVal = allValues.minOrNull() ?: 0.0
        val maxVal = allValues.maxOrNull() ?: 1.0
        val range = (maxVal - minVal).takeIf { it > 0.0 } ?: 1.0

        fun yFor(value: Double): Float {
            val normalized = ((value - minVal) / range).toFloat().coerceIn(0f, 1f)
            return size.height * (1f - normalized)
        }

        // Dashed target threshold line
        val targetY = yFor(targetPrice)
        val dashWidth = 10f
        var x = 0f
        while (x < size.width) {
            drawLine(
                color = SniperColors.Emerald.copy(alpha = 0.5f),
                start = Offset(x, targetY),
                end = Offset((x + dashWidth).coerceAtMost(size.width), targetY),
                strokeWidth = 2f
            )
            x += dashWidth * 1.8f
        }

        if (prices.size == 1) {
            drawCircle(
                color = SniperColors.ElectricBlue,
                radius = 5f,
                center = Offset(size.width / 2f, yFor(prices[0]))
            )
            return@Canvas
        }

        val stepX = size.width / (prices.size - 1).toFloat()
        val linePath = Path()
        val fillPath = Path()
        prices.forEachIndexed { idx, price ->
            val px = idx * stepX
            val py = yFor(price)
            if (idx == 0) {
                linePath.moveTo(px, py)
                fillPath.moveTo(px, size.height)
                fillPath.lineTo(px, py)
            } else {
                linePath.lineTo(px, py)
                fillPath.lineTo(px, py)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    SniperColors.ElectricBlue.copy(alpha = 0.25f),
                    Color.Transparent
                )
            )
        )
        drawPath(
            path = linePath,
            color = SniperColors.ElectricBlue,
            style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        val lastPrice = prices.last()
        val lastColor = if (lastPrice <= targetPrice) SniperColors.Emerald else SniperColors.ElectricBlue
        drawCircle(
            color = lastColor,
            radius = 5.5f,
            center = Offset(size.width, yFor(lastPrice))
        )
    }
}
