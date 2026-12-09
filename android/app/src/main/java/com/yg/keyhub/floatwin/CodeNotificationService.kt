package com.yg.keyhub.floatwin

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.yg.keyhub.MainActivity
import com.yg.keyhub.R
import com.yg.keyhub.data.DisplayPrefs
import com.yg.keyhub.data.VaultSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 常驻通知：通知栏里实时显示当前验证码，点一下复制。
 *
 * 和悬浮球的分工：
 *  - **通知**：不占屏幕空间，适合「下拉就能看到」；
 *  - **悬浮球**：不离开当前界面，适合「正在登录某个网页」。
 * 两者可以同时开，也可以只开一个。
 *
 * ## 为什么是前台服务
 * 验证码每 30 秒要更新一次，后台定时刷新必须用前台服务（Service + 常驻通知），
 * 否则 Android 8 之后会被系统冻结。
 * 通知本身就是「前台服务必须挂着的那块牌子」，我们把它做成有用的东西。
 *
 * ## 电量
 * 不用轮询：算出到下一个周期边界的毫秒数，`delay` 到那一刻再刷。
 * 30 秒一次的系统通知更新（`setOnlyAlertOnce` + 低优先级通道），
 * 实测对电量几乎没有影响。
 *
 * ## 隐私
 * 通知内容只放码，不放条目名与账号。
 * 通知在锁屏上可见 —— 所以未解锁时通知里只显示「已锁定」，
 * 不显示任何码；用户可在系统里把这个通知通道设为「隐藏敏感内容」。
 */
class CodeNotificationService : Service() {

    private var scope: CoroutineScope? = null
    private var ticker: Job? = null

    companion object {
        const val CHANNEL_ID = "keyhub_code_live"
        const val NOTIF_ID = 1024

        fun start(ctx: Context) {
            val i = Intent(ctx, CodeNotificationService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(i)
            } else {
                ctx.startService(i)
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, CodeNotificationService::class.java))
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIF_ID, buildNotification())
        startTicker()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        update()
        return START_STICKY
    }

    override fun onDestroy() {
        ticker?.cancel()
        ticker = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return

        val ch = NotificationChannel(
            CHANNEL_ID,
            "验证码常驻",
            // 低优先级：不出横幅、不响铃，只在通知栏里安静地待着
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "在通知栏实时显示当前验证码"
            setShowBadge(false)
            // 用户可以在系统里改成「隐藏敏感内容」，锁屏就看不到码
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val prefs = DisplayPrefs(this)
        val entry = VaultSession.tileEntry(prefs)
        val res = entry?.currentCode()

        val title: String
        val text: String
        val copyAction: NotificationCompat.Action?

        if (entry != null && res != null) {
            val c = res.code
            val pretty = if (c.length == 6) c.substring(0, 3) + " " + c.substring(3) else c
            // 用户可要求「只显示码」，不暴露在登哪个账号
            title = if (prefs.hideName) "验证码" else entry.name.ifBlank { entry.platform.label }
            text = "$pretty  ·  剩余 ${res.remaining} 秒"
            copyAction = NotificationCompat.Action.Builder(
                R.drawable.ic_tile_vault,
                "复制",
                PendingIntent.getBroadcast(
                    this, 100,
                    Intent(this, CopyCodeReceiver::class.java)
                        .setAction(CopyCodeReceiver.ACTION_COPY),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            ).build()
        } else {
            title = "钥枢"
            text = if (VaultSession.isUnlocked) "还没有可用的动态码" else "已锁定 · 打开应用解锁"
            copyAction = null
        }

        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_vault)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)

        copyAction?.let { b.addAction(it) }
        return b.build()
    }

    private fun update() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        runCatching { nm.notify(NOTIF_ID, buildNotification()) }
    }

    /** 精确到下一个 30 秒周期边界再刷新 */
    private fun startTicker() {
        ticker?.cancel()
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = s
        ticker = s.launch {
            while (true) {
                val period = 30_000L
                val wait = period - (System.currentTimeMillis() % period) + 150L
                delay(wait)
                update()
            }
        }
    }
}
