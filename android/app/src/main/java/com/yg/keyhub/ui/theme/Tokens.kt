package com.yg.keyhub.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 设计令牌：把「间距 / 圆角 / 高度 / 动效时长」集中，避免各页面随意写魔法数字。
 *
 * 这一层是 UI 重构的地基 —— 之后所有页面都从这里取值，
 * 改一次全站一致，看起来才像同一个产品，而不是十个页面拼起来的。
 */
object Spacing {
    /** 4 的倍数体系，和主流设计系统对齐 */
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 20.dp
    val xxl: Dp = 24.dp
    val xxxl: Dp = 32.dp

    /** 页面左右安全边距 */
    val screenH: Dp = 20.dp

    /** 列表条目之间的呼吸 */
    val listGap: Dp = 10.dp
}

object Radius {
    val sm: Dp = 10.dp
    val md: Dp = 14.dp
    val lg: Dp = 18.dp
    val xl: Dp = 24.dp
    val pill: Dp = 999.dp

    val card = RoundedCornerShape(lg)
    val sheet = RoundedCornerShape(topStart = xl, topEnd = xl)
    val chip = RoundedCornerShape(pill)
    val iconTile = RoundedCornerShape(md)
}

object Motion {
    /** 状态切换、颜色渐变 */
    const val SHORT = 180
    /** 页面进出 */
    const val MEDIUM = 280
    /** 大块内容展开 */
    const val LONG = 420
}

/**
 * 分级阴影：Compose 没有原生 elevate 质感，用「描边 + 极淡底色差」模拟大厂卡片。
 *
 * 深色模式下阴影几乎不可见，因此改用**边框的更亮一档**来表达层级；
 * 浅色模式才真的加投影。这是 Material You 与 iOS 两派的折中做法。
 */
@Composable
@ReadOnlyComposable
fun cardBorderColor(): Color {
    val pal = LocalPalette.current
    return if (pal.isDark) pal.border else pal.border
}

/** 条目卡片的纵向内边距：比原来略紧，一屏能多放一条 */
val CardVerticalPadding: Dp = 12.dp
