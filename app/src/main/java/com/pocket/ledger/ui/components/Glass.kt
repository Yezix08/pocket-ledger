package com.pocket.ledger.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocket.ledger.ui.theme.GlassFill
import com.pocket.ledger.ui.theme.TextDim

/**
 * 毛玻璃卡片（iOS / Windows 11 质感，纯矢量模拟，性能安全）：
 * - 竖向半透明渐变做"厚度"
 * - 渐变细边框（顶部亮、底部暗）模拟玻璃边缘折射
 * - 顶部 42% 高度的白色高光，模拟环境光反射
 * - 柔和阴影，让卡片从壁纸上"浮"起来
 *
 * 说明：真正的 backdrop blur（把卡片背后的像素实时模糊）在 Compose 里没有廉价实现，
 * 逐卡 RenderEffect 会把每张卡片都栅格化一次，列表里必掉帧。这里改用
 * "半透明渐变 + 细白边 + 高光 + 阴影"的经典模拟；壁纸层的整体虚化仍由
 * 设置里的"背景虚化"开关负责（那一次模糊是全屏一次的成本）。
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    fill: Color = GlassFill,
    corner: Dp = 22.dp,
    elevation: Dp = 8.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    borderColor: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(corner)
    val top = fill.copy(alpha = (fill.alpha * 1.32f).coerceAtMost(1f))
    val bottom = fill.copy(alpha = (fill.alpha * 0.84f).coerceAtLeast(0.10f))
    val edge = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.06f)),
    )
    val borderBrush = if (borderColor == Color.Unspecified) {
        edge
    } else {
        Brush.verticalGradient(listOf(borderColor, borderColor.copy(alpha = borderColor.alpha * 0.45f)))
    }

    Box(
        modifier = modifier
            .shadow(elevation = elevation, shape = shape, clip = false)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(top, fill, bottom)))
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
    ) {
        // 环境光高光（只在顶部，越往下越透明）
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.10f),
                        0.42f to Color.Transparent,
                    ),
                ),
        )
        // 顶部一条细亮边，玻璃边缘的反光
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(0.86f)
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.42f), Color.Transparent),
                    ),
                ),
        )
        Column(Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    onTrailingClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(width = 3.dp, height = 14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.weight(1f))
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = if (onTrailingClick != null) Modifier.clickable { onTrailingClick() } else Modifier,
            )
        }
    }
}

@Composable
fun PillTag(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.16f))
            .border(BorderStroke(1.dp, color.copy(alpha = 0.45f)), RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(text, color = color, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun Dot(color: Color, size: Dp = 8.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

@Composable
fun AmountText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
) {
    Text(text = text, color = color, style = style, modifier = modifier)
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("( ˘•ω•˘ )", color = TextDim.copy(alpha = 0.7f), fontSize = 20.sp)
        Spacer(Modifier.size(6.dp))
        Text(text, color = TextDim, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun LabelValue(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, color = TextDim, style = MaterialTheme.typography.labelSmall)
        Text(value, color = valueColor, style = MaterialTheme.typography.titleMedium)
    }
}
