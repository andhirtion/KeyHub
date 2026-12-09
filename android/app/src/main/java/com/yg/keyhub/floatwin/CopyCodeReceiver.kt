package com.yg.keyhub.floatwin

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.yg.keyhub.data.DisplayPrefs
import com.yg.keyhub.data.VaultSession

/**
 * 通知栏「复制」按钮的接收器。
 *
 * 用 BroadcastReceiver 而不是在 Service 里处理，是因为
 * NotificationCompat.Action 的点击只能挂 PendingIntent，
 * 而 Service 的 PendingIntent 在 Android 12+ 后台启动限制下行为不稳定。
 * 广播是确定的，而且这个动作极轻（读内存里的码 → 写剪贴板）。
 */
class CopyCodeReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_COPY = "com.yg.keyhub.action.COPY_CODE"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_COPY) return

        val entry = VaultSession.tileEntry(DisplayPrefs(context)) ?: return
        val res = entry.currentCode() ?: return

        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("验证码", res.code))

        Toast.makeText(context, "已复制 ${res.code}", Toast.LENGTH_SHORT).show()
    }
}
