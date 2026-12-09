package com.yg.keyhub.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.yg.keyhub.MainActivity
import com.yg.keyhub.R
import com.yg.keyhub.data.DisplayPrefs
import com.yg.keyhub.data.VaultSession

/**
 * 桌面小组件：不打开 App，桌面上直接看码。
 *
 * ## 为什么用 RemoteViews 而不是 Glance
 * Glance 会引入 compose-runtime-glance 依赖（约 1.5MB），
 * 而这个组件只有「一个大数字 + 一个名称」两行内容，
 * RemoteViews 完全够用，且更新路径更可控。
 *
 * ## 刷新策略
 * 系统对 `updatePeriodMillis` 的最小间隔是 30 分钟，靠它刷 30 秒周期的 TOTP 不可能。
 * 所以：
 *  1. `updatePeriodMillis = 0`（关掉系统定时）；
 *  2. 组件可见时（`onEnabled` / 点击）主动刷一次；
 *  3. 用户点小组件 = 强制刷新 + 复制当前码。
 * 真正的「秒级」刷新交给 App 在前台时的推送（见 [pushUpdate]）。
 *
 * 这是有意取舍：后台常驻定时器要唤醒 CPU，为了一个小组件不值得。
 */
class CodeWidgetProvider : AppWidgetProvider() {

    companion object {
        /** App 在前台且解锁时调用，把最新码推到桌面 */
        fun pushUpdate(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx) ?: return
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, CodeWidgetProvider::class.java))
            if (ids == null || ids.isEmpty()) return
            ids.forEach { id ->
                runCatching { mgr.updateAppWidget(id, buildViews(ctx)) }
            }
        }

        private fun buildViews(ctx: Context): RemoteViews {
            val views = RemoteViews(ctx.packageName, R.layout.widget_code)

            val entry = VaultSession.tileEntry(DisplayPrefs(ctx))
            val res = entry?.currentCode()

            if (entry != null && res != null) {
                val c = res.code
                views.setTextViewText(
                    R.id.widget_code,
                    if (c.length == 6) c.substring(0, 3) + " " + c.substring(3) else c
                )
                views.setTextViewText(
                    R.id.widget_name,
                    entry.name.ifBlank { entry.platform.label }
                )
                views.setTextViewText(R.id.widget_hint, "${res.remaining}s")
            } else {
                views.setTextViewText(R.id.widget_code, "—— ——")
                views.setTextViewText(
                    R.id.widget_name,
                    if (VaultSession.isUnlocked) "无令牌" else "已锁定"
                )
                views.setTextViewText(R.id.widget_hint, "点按解锁")
            }

            // 点整块 -> 刷新；点角落 -> 打开 App
            val open = Intent(ctx, MainActivity::class.java)
            val pi = android.app.PendingIntent.getActivity(
                ctx, 0, open,
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_root, pi)
            return views
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { id ->
            runCatching { appWidgetManager.updateAppWidget(id, buildViews(context)) }
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        pushUpdate(context)
    }
}
