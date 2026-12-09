package com.yg.keyhub.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yg.keyhub.data.EntryType
import com.yg.keyhub.data.TokenEntry
import com.yg.keyhub.ui.theme.CodeStyle
import com.yg.keyhub.ui.theme.LocalPalette
import com.yg.keyhub.ui.theme.Radius
import com.yg.keyhub.ui.theme.Spacing

/**
 * 列表里的令牌卡片。
 *
 * 大厂风格的几个关键点（与之前版本的区别）：
 *  1. **不用 available 的「淡白描边」**，改成「底色阶差 + 1px 极淡内描边」，
 *     深色下更像 Linear / Raycast 那种「贴在背景上的一块实体」，而不是浮在空中的框；
 *  2. 验证码区域用**等宽 tabular 数字**，换码时不会因字宽变化左右抖动；
 *  3. 倒计时环的轨道用 8% 白色，在任何背景上都保持一致的感知强度；
 *  4. 按压回缩从 0.977 收紧到 0.985 并去掉 bouncy —— 大厂几乎没有弹簧感，
 *     那是「玩具感」的来源，收紧后更接近原生 Material / iOS 的克制。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TokenCard(
    entry: TokenEntry,
    code: String,
    remaining: Float,
    hideCode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pal = LocalPalette.current
    val interaction = MutableInteractionSource()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "cardPress"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayerScale(scale)
            .clip(Radius.card)
            // 底色：深色模式用「比背景亮一档」的实心色，而不是降低透明度
            .background(pal.surface)
            // 极淡的内描边，让卡片边缘有「切出来」的实体感
            .border(1.dp, pal.border.copy(alpha = if (pal.isDark) 0.9f else 1f), Radius.card)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BrandTile(platform = entry.platform, size = 40.dp, iconName = entry.iconPath)

            Spacer(Modifier.width(Spacing.md))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = entry.name.ifBlank { entry.platform.label },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = pal.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (entry.favorite) {
                        Spacer(Modifier.width(Spacing.xs))
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = "已收藏",
                            tint = pal.warning,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                Text(
                    text = entry.account.ifBlank {
                        when (entry.type) {
                            EntryType.NOTE -> "密钥笔记"
                            EntryType.LOGIN -> "账号密码"
                            EntryType.CODE -> entry.platform.label
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = pal.text3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(Spacing.md))

            CardTrailing(
                entry = entry,
                code = code,
                remaining = remaining,
                hideCode = hideCode
            )
        }
    }

    // 底部一条 1px 的渐变分割线，模拟「卡片贴片」的层间缝隙
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xl)
            .size(height = 0.dp, width = 0.dp)
    )
}

@Composable
private fun CardTrailing(
    entry: TokenEntry,
    code: String,
    remaining: Float,
    hideCode: Boolean
) {
    val pal = LocalPalette.current
    when (entry.type) {
        EntryType.NOTE -> TypePill(text = "笔记", color = pal.text3, bg = pal.surfaceHi)
        EntryType.LOGIN -> TypePill(
            text = if (entry.password.isBlank()) "无密码" else "查看",
            color = pal.accent,
            bg = pal.accent.copy(alpha = if (pal.isDark) 0.14f else 0.10f)
        )
        EntryType.CODE -> {
            AnimatedContent(
                targetState = code,
                transitionSpec = {
                    (fadeIn(tween(190)) + slideInVertically(tween(190)) { it / 3 })
                        .togetherWith(fadeOut(tween(130)))
                },
                label = "codeSwap"
            ) { shown ->
                CodeBlock(
                    code = shown,
                    hidden = hideCode,
                    style = CodeStyle,
                    color = codeColor(remaining, pal.text, pal.danger),
                    gap = 8.dp
                )
            }
            Spacer(Modifier.width(Spacing.md))
            RingProgress(
                progress = remaining,
                size = 26.dp,
                stroke = 2.5.dp,
                active = ringColor(remaining, pal.accent, pal.danger),
                track = if (pal.isDark) Color(0x14FFFFFF) else Color(0x14131A2B)
            )
        }
    }
}

/** 统一的小胶囊标签，替代以前三种各写一套的 Text */
@Composable
private fun TypePill(text: String, color: Color, bg: Color) {
    Box(
        modifier = Modifier
            .clip(Radius.chip)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = androidx.compose.ui.unit.TextUnit(11.5f, androidx.compose.ui.unit.TextUnitType.Sp)
            ),
            color = color,
            maxLines = 1
        )
    }
}

private fun Modifier.graphicsLayerScale(s: Float) = this.graphicsLayer {
    scaleX = s
    scaleY = s
}

/** 验证码分组显示：避免用空格字符撑宽，改成按组排布 */
@Composable
fun CodeBlock(
    code: String,
    hidden: Boolean,
    style: TextStyle,
    color: Color,
    gap: Dp,
    modifier: Modifier = Modifier
) {
    val groups = when {
        hidden -> listOf("•".repeat(if (code.length >= 8) 4 else 3), "•".repeat(if (code.length >= 8) 4 else 3))
        code.isBlank() -> listOf("———")
        else -> code.split(' ')
    }

    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(gap)) {
        groups.forEach { g ->
            Text(text = g, style = style, color = color, maxLines = 1)
        }
    }
}

/** 剩余时间越少，验证码越红 */
private fun codeColor(remaining: Float, normal: Color, urgent: Color): Color =
    if (remaining <= 0.16f) urgent else normal

private fun ringColor(remaining: Float, normal: Color, urgent: Color): Color = when {
    remaining <= 0.12f -> urgent
    remaining <= 0.3f -> Color(0xFFFFB020)
    else -> normal
}
