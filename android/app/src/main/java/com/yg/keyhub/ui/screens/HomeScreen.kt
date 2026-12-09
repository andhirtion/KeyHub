package com.yg.keyhub.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yg.keyhub.ui.components.AppLogo
import com.yg.keyhub.ui.components.staggerIn
import com.yg.keyhub.ui.components.tactile
import com.yg.keyhub.ui.theme.LocalPalette
import com.yg.keyhub.ui.theme.Radius
import com.yg.keyhub.ui.theme.Spacing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.tween

/**
 * 主界面。
 *
 * 重构取向：**去掉「重装饰」，换成「重信息层级」**。
 *
 * 原来的版本有几处典型的「学生作品感」：
 *  - 4 张等高卡片，每张都带自己的渐变描边，颜色多到互相抢；
 *  - 背景两个大光晕 + 呼吸动画，长时间看会觉得吵；
 *  - 每张卡片都是「图标 + 标题 + 副标题 + 箭头」的完全对称结构，
 *    四个入口看起来一样重，用户不知道先点哪个。
 *
 * 现在的做法：
 *  - 主入口（令牌）用一块**宽卡**承载，是唯一的视觉焦点；
 *  - 其余三个入口收成**紧凑列表行**，降低权重；
 *  - 光晕只保留一处，强度降到原来的 40%，交给呼吸动画；
 *  - 底部安全信息改成一行极小的字，不再用三个胶囊抢注意力。
 *
 * 这是 Linear / Raycast / Things 都在用的「焦点 + 静默」结构。
 */
@Composable
fun HomeScreen(
    total: Int,
    codes: Int,
    logins: Int,
    onCode: () -> Unit,
    onLogin: () -> Unit,
    onTools: () -> Unit,
    onSettings: () -> Unit
) {
    val pal = LocalPalette.current

    Box(modifier = Modifier.fillMaxSize()) {
        // ── 单一光晕：只在左上角，强度克制的背景氛围 ──────────
        val breathe = rememberInfiniteTransition(label = "homeGlow")
        val glow by breathe.animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    6400,
                    easing = com.yg.keyhub.ui.components.AppEase
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "glow"
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp)
        ) {
            val r = size.width * 0.85f
            val c = Offset(size.width * 0.06f, -size.height * 0.10f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        pal.accent.copy(alpha = 0.13f * glow),
                        Color.Transparent
                    ),
                    center = c,
                    radius = r
                ),
                radius = r,
                center = c
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenH)
        ) {
            Spacer(Modifier.height(28.dp))

            // ── 品牌区：Logo 缩小，把注意力让给下面的内容 ──────
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.staggerIn(0, stepMs = 0)
            ) {
                AppLogo(size = 44.dp)
                Spacer(Modifier.width(Spacing.md))
                Column {
                    Text(
                        text = "钥枢",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = pal.text,
                        letterSpacing = 0.5.sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (total == 0) "还没有条目" else "$total 个条目 · 仅存本机",
                        fontSize = 12.sp,
                        color = pal.text3
                    )
                }
            }

            Spacer(Modifier.height(30.dp))

            // ── 区块标题：大厂风格里几乎必有，用来分组而非装饰 ──
            SectionLabel("快速访问")

            Spacer(Modifier.height(10.dp))

            // ── 主入口：唯一的大卡 ────────────────────────────
            PrimaryCard(
                modifier = Modifier.staggerIn(1),
                icon = Icons.Filled.Key,
                tint = pal.accent,
                title = "动态验证码",
                sub = if (codes == 0) "扫码或粘贴导入你的第一个令牌" else "$codes 个令牌正在出码",
                onClick = onCode
            )

            Spacer(Modifier.height(Spacing.listGap))

            // ── 次入口：紧凑行，权重明显低于主卡 ──────────────
            Column(
                modifier = Modifier
                    .clip(Radius.card)
                    .background(pal.surface)
                    .border(1.dp, pal.border, Radius.card)
            ) {
                ListRow(
                    icon = Icons.Filled.Lock,
                    tint = pal.accent2,
                    title = "账号密码",
                    sub = if (logins == 0) "保存网站登录凭据" else "$logins 条记录",
                    onClick = onLogin,
                    modifier = Modifier.staggerIn(2)
                )
                RowDivider()
                ListRow(
                    icon = Icons.Filled.Build,
                    tint = pal.text2,
                    title = "工具箱",
                    sub = "扫码 · 粘贴导入 · 密钥生成",
                    onClick = onTools,
                    modifier = Modifier.staggerIn(3)
                )
                RowDivider()
                ListRow(
                    icon = Icons.Filled.Settings,
                    tint = pal.text2,
                    title = "设置",
                    sub = "外观 · 安全 · 云备份",
                    onClick = onSettings,
                    modifier = Modifier.staggerIn(4)
                )
            }

            Spacer(Modifier.height(24.dp))

            // ── 安全声明：一行小字，不再用三个胶囊抢注意力 ────
            Text(
                text = "AES-256-GCM 本地加密 · PBKDF2 25 万次 · 无后端无统计",
                fontSize = 10.5.sp,
                color = pal.text3.copy(alpha = 0.85f),
                modifier = Modifier.staggerIn(5)
            )

            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    val pal = LocalPalette.current
    Text(
        text = text,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        color = pal.text3,
        letterSpacing = 0.6.sp
    )
}

/** 列表行之间的 1px 分割，左缩进对齐文字，这是 iOS 设置页的标准做法 */
@Composable
private fun RowDivider() {
    val pal = LocalPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 56.dp)
            .height(0.7.dp)
            .background(pal.border.copy(alpha = if (pal.isDark) 0.7f else 1f))
    )
}

/**
 * 主卡：应用里唯一带渐变描边的元素。
 * 渐变只在边框顶部出现，避免整张卡片发光。
 */
@Composable
private fun PrimaryCard(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    tint: Color,
    title: String,
    sub: String,
    onClick: () -> Unit
) {
    val pal = LocalPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .tactile(onClick, scaleTo = 0.975f)
            .clip(Radius.card)
            .background(pal.surface)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        tint.copy(alpha = if (pal.isDark) 0.42f else 0.34f),
                        pal.border
                    )
                ),
                shape = Radius.card
            )
            .padding(horizontal = Spacing.lg, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(Radius.iconTile)
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(23.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 16.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = pal.text
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = sub,
                fontSize = 12.sp,
                color = pal.text3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(Spacing.sm))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = pal.text3.copy(alpha = 0.7f),
            modifier = Modifier.size(19.dp)
        )
    }
}

/** 紧凑列表行：高度 58dp，比主卡低一档的信息权重 */
@Composable
private fun ListRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    sub: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pal = LocalPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .tactile(onClick, scaleTo = 0.985f)
            .padding(horizontal = Spacing.lg, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(Radius.sm))
                .background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = pal.text
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = sub,
                fontSize = 11.5.sp,
                color = pal.text3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = pal.text3.copy(alpha = 0.5f),
            modifier = Modifier.size(16.dp)
        )
    }
}
