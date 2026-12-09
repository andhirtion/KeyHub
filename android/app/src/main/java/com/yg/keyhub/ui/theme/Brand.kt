package com.yg.keyhub.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 品牌色。
 *
 * 与 `res/values/colors.xml`、图标矢量、悬浮球、小组件共用同一组值 ——
 * 任何一处改了，其它地方必须同步，否则会出现「桌面图标和 App 内不是一个色」。
 */
object Brand {
    /** 主紫 */
    const val ACCENT = 0xFF8B5CF6.toInt()

    /** 次青 */
    const val ACCENT2 = 0xFF38BDF8.toInt()

    /** 引用的 Compose 版本，给 UI 层用 */
    val accent: Color get() = Color(ACCENT)
    val accent2: Color get() = Color(ACCENT2)
}
