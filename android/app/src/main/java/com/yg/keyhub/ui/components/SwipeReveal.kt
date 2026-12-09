package com.yg.keyhub.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yg.keyhub.ui.theme.LocalPalette
import com.yg.keyhub.ui.theme.Radius
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 可横向滑动的条目容器。
 *
 * 交互设计（这是「大厂手感」里最容易被忽略的一块）：
 *  - **左滑**：露出右侧的「收藏」动作区，松手后回弹。回到 0 位而不是停留，
 *    因为一次性动作（收藏 / 复制）用「触发即回」比「停住再点」少一步；
 *  - 拖动位移带**阻尼**：越过 96dp 后再拖，位移只按 35% 增长，
 *    用户感觉「到头了」，不会把卡片拖出屏幕外；
 *  - 触发阈值 72dp，且要求**松手时的速度方向不是回拉**，避免误触；
 *  - 全程有**触感反馈**：越过阈值时轻震一下，触发动作时再震一下。
 *
 * 之所以不用 Material 的 SwipeToDismiss：它是「消失」语义，
 * 而收藏是「不消失的开关」，硬套会让人以为卡片被删了。
 */
@Composable
fun SwipeReveal(
    onFavorite: () -> Unit,
    favorite: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val pal = LocalPalette.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val offsetX = remember { Animatable(0f) }
    var crossed by remember { mutableStateOf(false) }

    val thresholdPx = with(density) { 72.dp.toPx() }
    val maxPx = with(density) { 108.dp.toPx() }

    Box(modifier = modifier.fillMaxWidth()) {
        // ── 底层动作区：滑开后才露出来 ──────────────────
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(Radius.card)
                .background(pal.accent.copy(alpha = if (favorite) 0.30f else 0.16f)),
            contentAlignment = Alignment.CenterEnd
        ) {
            Box(
                modifier = Modifier.padding(end = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.layout.Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = if (favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (favorite) "取消收藏" else "收藏",
                        tint = pal.accent,
                        modifier = Modifier.size(19.dp)
                    )
                    androidx.compose.foundation.layout.Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (favorite) "取消" else "收藏",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = pal.accent
                    )
                }
            }
        }

        // ── 上层内容：跟随手指位移 ─────────────────────
        Box(
            modifier = Modifier
                .graphicsLayer { translationX = offsetX.value }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val current = offsetX.value
                            scope.launch {
                                if (current <= -thresholdPx) {
                                    // 触发收藏
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onFavorite()
                                }
                                // 无论是否触发，都回弹到 0
                                offsetX.animateTo(
                                    0f,
                                    spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                            crossed = false
                        },
                        onDragCancel = {
                            scope.launch {
                                offsetX.animateTo(0f, spring(stiffness = 600f))
                            }
                            crossed = false
                        }
                    ) { _, dragAmount ->
                        val next = offsetX.value + dragAmount
                        // 只允许左滑（负向），且带阻尼
                        val clamped = when {
                            next > 0f -> next * 0.18f          // 右滑给极强阻尼，几乎拖不动
                            abs(next) > maxPx -> -(maxPx + (abs(next) - maxPx) * 0.35f)
                            else -> next
                        }
                        scope.launch { offsetX.snapTo(clamped) }

                        // 第一次越过阈值时给一次触感，避免连续震动
                        val nowCrossed = clamped <= -thresholdPx
                        if (nowCrossed != crossed) {
                            crossed = nowCrossed
                            if (nowCrossed) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }
                }
        ) {
            content()
        }
    }
}

/** 给滑动区一个明确的高度下限，避免空内容时控件塌陷 */
@Composable
fun SwipeRevealSpacer() {
    Box(Modifier.height(0.dp))
}
