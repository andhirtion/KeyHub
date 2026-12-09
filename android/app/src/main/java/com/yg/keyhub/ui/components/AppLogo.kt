package com.yg.keyhub.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 应用图标（应用内绘制版）。
 *
 * ⚠️ 这里的每个坐标都必须与 `res/drawable/ic_launcher_foreground.xml`
 * 和 `ic_launcher_background.xml` 严格一致，否则会出现
 * 「桌面图标和 App 里 Logo 不是一个东西」的割裂感。
 *
 * 图形构成（108 视口）：
 *   背景：深靛对角渐变 + 中心紫光（54,52 r=52）+ 右下冷光（96,100 r=58）
 *   前景：三道向心弧（上/左/右，圆心距中心 27，半径 9，线宽 4.6）
 *         钥匙环（54,46 r=15，线宽 7）
 *         钥匙柄梯形 (48.5,58)-(59.5,58)-(58,72)-(50,72)
 *         两根钥匙齿
 */
@Composable
fun AppLogo(size: Dp = 58.dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.29f))
            .background(Color(0xFF1E1838))
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val s = this.size.minDimension
            val u = s / 108f

            // ── 背景：对角渐变 ──────────────────────────
            drawRect(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF3B2768),
                        Color(0xFF1E1838),
                        Color(0xFF090A12)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(s, s)
                )
            )
            // 中心紫光
            drawRect(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0x5C8B5CF6),
                        Color(0x1A8B5CF6),
                        Color(0x008B5CF6)
                    ),
                    center = Offset(54f * u, 52f * u),
                    radius = 52f * u
                )
            )
            // 右下冷光
            drawRect(
                Brush.radialGradient(
                    colors = listOf(Color(0x4038BDF8), Color(0x0038BDF8)),
                    center = Offset(96f * u, 100f * u),
                    radius = 58f * u
                )
            )

            // ── 前景：三道向心弧 ────────────────────────
            val arcW = 4.6f * u
            val arcColor = Color.White

            // 上弧：圆心 (54,27)，取上半圆
            drawArc(
                color = arcColor,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset((54f - 9f) * u, (27f - 9f) * u),
                size = Size(18f * u, 18f * u),
                style = Stroke(width = arcW, cap = StrokeCap.Round)
            )
            // 左弧：圆心 (27,54)，取左半圆
            drawArc(
                color = arcColor,
                startAngle = 90f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset((27f - 9f) * u, (54f - 9f) * u),
                size = Size(18f * u, 18f * u),
                style = Stroke(width = arcW, cap = StrokeCap.Round)
            )
            // 右弧：圆心 (81,54)，取右半圆
            drawArc(
                color = arcColor,
                startAngle = -90f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset((81f - 9f) * u, (54f - 9f) * u),
                size = Size(18f * u, 18f * u),
                style = Stroke(width = arcW, cap = StrokeCap.Round)
            )

            // ── 钥匙环：圆心 (54,46) 半径 15 ─────────────
            drawCircle(
                color = Color.White,
                radius = 15f * u,
                center = Offset(54f * u, 46f * u),
                style = Stroke(width = 7f * u)
            )

            // ── 钥匙柄：梯形 ────────────────────────────
            val stem = Path().apply {
                moveTo(48.5f * u, 58f * u)
                lineTo(59.5f * u, 58f * u)
                lineTo(58f * u, 72f * u)
                lineTo(50f * u, 72f * u)
                close()
            }
            drawPath(stem, Color(0xFFF6F1FF))

            // ── 钥匙齿：两根 ────────────────────────────
            val tooth1 = Path().apply {
                moveTo(56.6f * u, 62.6f * u)
                lineTo(64.6f * u, 62.6f * u)
                lineTo(64.6f * u, 66.8f * u)
                lineTo(56.6f * u, 66.8f * u)
                close()
            }
            drawPath(tooth1, Color(0xFFE6DCFF))

            val tooth2 = Path().apply {
                moveTo(56.6f * u, 68.2f * u)
                lineTo(62.4f * u, 68.2f * u)
                lineTo(62.4f * u, 71.4f * u)
                lineTo(56.6f * u, 71.4f * u)
                close()
            }
            drawPath(tooth2, Color(0xFFE6DCFF))
        }
    }
}
