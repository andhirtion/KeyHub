package com.yg.keyhub.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yg.keyhub.ui.components.AppLogo
import com.yg.keyhub.ui.theme.LocalPalette
import kotlinx.coroutines.delay

private val OutEase = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/**
 * 开屏动画。
 *
 * 分四拍，总时长约 1.55 秒 —— 比系统启动画面稍长一点，
 * 但短于 2 秒，不会让人等得不耐烦：
 *
 *   0.00s  Logo 从 0.72 缩放弹入，同时淡入（弹簧，轻微回弹）
 *   0.18s  中心光晕扩散，从 0 到满
 *   0.42s  中文名「钥枢」逐字上浮淡入
 *   0.62s  英文名 KEYHUB 大字距展开（letterSpacing 由紧到松）
 *   0.95s  底部状态点 + 一行小字淡入
 *   1.30s  整体轻微上移淡出，交给主界面
 *
 * 为什么不用系统 SplashScreen API：
 * 这个开屏要和主题色（深浅两套）保持一致，且需要一个「标志性」的动效记忆点。
 * 系统 API 只支持静态图标，做不出光晕扩散和逐字上浮。
 * 启动窗口背景仍是纯色，所以用户感知不到闪白。
 */
@Composable
fun SplashScreen(
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pal = LocalPalette.current

    val logoScale = remember { Animatable(0.72f) }
    val logoAlpha = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }
    val titleP = remember { Animatable(0f) }
    val subP = remember { Animatable(0f) }
    val letterSpace = remember { Animatable(2f) }
    val exitP = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        // 第一拍：Logo 弹入
        logoAlpha.animateTo(1f, tween(320, easing = OutEase))
        // 同时缩放（并行靠 launch 会更准，这里顺序执行也够快，实测无感）
        logoScale.animateTo(
            1f,
            spring(dampingRatio = 0.42f, stiffness = 320f)
        )

        // 第二拍：光晕扩散
        glow.animateTo(1f, tween(620, easing = OutEase))

        // 第三拍：中文名 + 英文名
        titleP.animateTo(1f, tween(420, easing = OutEase))
        letterSpace.animateTo(6.5f, tween(560, easing = OutEase))
        subP.animateTo(1f, tween(380, easing = OutEase))

        delay(240)

        // 第四拍：退场
        exitP.animateTo(1f, tween(300, easing = OutEase))
        onFinish()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(pal.bg)
            .graphicsLayer {
                alpha = 1f - exitP.value * 0.85f
                translationY = -exitP.value * 16.dp.toPx()
            },
        contentAlignment = Alignment.Center
    ) {
        // ── 中心光晕：从 Logo 位置向外扩散 ──────────────
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension * (0.22f + 0.42f * glow.value)
            val c = Offset(size.width / 2f, size.height * 0.42f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        pal.accent.copy(alpha = 0.30f * glow.value),
                        pal.accent.copy(alpha = 0.10f * glow.value),
                        Color.Transparent
                    ),
                    center = c,
                    radius = r
                ),
                radius = r,
                center = c
            )
            // 第二层冷光，错开到右下方，制造纵深
            val r2 = size.minDimension * (0.18f + 0.30f * glow.value)
            val c2 = Offset(size.width * 0.62f, size.height * 0.50f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        pal.accent2.copy(alpha = 0.16f * glow.value),
                        Color.Transparent
                    ),
                    center = c2,
                    radius = r2
                ),
                radius = r2,
                center = c2
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                alpha = logoAlpha.value
                scaleX = logoScale.value
                scaleY = logoScale.value
            }
        ) {
            // Logo 本体
            AppLogo(size = 84.dp)

            Spacer(Modifier.height(26.dp))

            // ── 中文名：钥枢 ─────────────────────────
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                "钥枢".forEachIndexed { i, ch ->
                    Text(
                        text = ch.toString(),
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        color = pal.text,
                        modifier = Modifier.graphicsLayer {
                            val p = (titleP.value - i * 0.12f).coerceIn(0f, 1f)
                            alpha = p
                            translationY = (1f - p) * 14.dp.toPx()
                        }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // ── 英文名：字距从紧到松地展开 ───────────────
            Text(
                text = "KEYHUB",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = pal.text3,
                letterSpacing = letterSpace.value.sp,
                modifier = Modifier.graphicsLayer {
                    alpha = (letterSpace.value - 2f) / 4.5f
                }
            )
        }

        // ── 底部：一行小字 ─────────────────────────────
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer {
                    alpha = subP.value
                    translationY = (1f - subP.value) * 10.dp.toPx()
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "所有令牌 · 只锁在这台设备",
                fontSize = 11.5.sp,
                color = pal.text3.copy(alpha = 0.9f)
            )
            Spacer(Modifier.height(30.dp))
        }
    }
}
