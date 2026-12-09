package com.yg.keyhub.data

import android.content.Context

/**
 * 悬浮球 / 通知栏的**条目选择**。
 *
 * 之前是硬编码「收藏优先，否则第一条」，用户没法指定。
 * 现在改成显式选择：用户自己挑要钉哪个令牌，选择结果持久化。
 *
 * 三种模式：
 *  - [Mode.AUTO]   自动：优先收藏，其次第一条（默认，保持旧行为）
 *  - [Mode.PINNED] 固定某一条（用 [pinnedId]）
 *  - [Mode.ROTATE] 轮换：多条收藏之间轮换，每次换码轮到下一条
 */
class DisplayPrefs(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("keyhub_display", Context.MODE_PRIVATE)

    enum class Mode { AUTO, PINNED, ROTATE }

    var mode: Mode
        get() = runCatching {
            Mode.valueOf(prefs.getString(K_MODE, Mode.AUTO.name) ?: Mode.AUTO.name)
        }.getOrDefault(Mode.AUTO)
        set(v) = prefs.edit().putString(K_MODE, v.name).apply()

    /** PINNED 模式下要显示的条目 id */
    var pinnedId: String
        get() = prefs.getString(K_PIN, "") ?: ""
        set(v) = prefs.edit().putString(K_PIN, v).apply()

    /** 通知栏是否只显示码、不显示条目名（更隐蔽） */
    var hideName: Boolean
        get() = prefs.getBoolean(K_HIDE_NAME, false)
        set(v) = prefs.edit().putBoolean(K_HIDE_NAME, v).apply()

    companion object {
        private const val K_MODE = "mode"
        private const val K_PIN = "pinned_id"
        private const val K_HIDE_NAME = "hide_name"
    }
}
