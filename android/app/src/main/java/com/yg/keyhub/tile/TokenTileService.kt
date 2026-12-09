package com.yg.keyhub.tile

import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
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
 * 快捷设置磁贴：下拉通知栏点一下就能看到 / 复制当前验证码。
 *
 * 这是「让码主动来到你面前」的最小实现，也是替代 Google Authenticator 的关键一步 ——
 * 用户不必「解锁手机 → 找到 App → 解锁保险箱 → 找到条目」四步，缩成一步。
 *
 * ## 显示规则
 *  - **未解锁**：显示「未解锁」，点一下打开 App 去解锁（不泄露任何信息）；
 *  - **已解锁且有令牌**：副标题直接显示 6 位码（形如 `285 417`）；
 *  - **已解锁但没令牌**：显示「无令牌」。
 *
 * ## 秒级刷新
 * TOTP 每 30 秒换码，磁贴必须在换码瞬间自己更新。
 * TileService 没有常驻定时器，做法是：`onStartListening()` 起协程，
 * 按**下一个整周期边界**精确刷新，`onStopListening()` 立刻取消 ——
 * 磁贴不在面板上时完全不耗电。
 */
class TokenTileService : TileService() {

    private var scope: CoroutineScope? = null
    private var ticker: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
        startAutoRefresh()
    }

    override fun onStopListening() {
        stopAutoRefresh()
        super.onStopListening()
    }

    override fun onDestroy() {
        stopAutoRefresh()
        super.onDestroy()
    }

    override fun onTileAdded() {
        super.onTileAdded()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val entry = VaultSession.tileEntry(DisplayPrefs(this))
        if (entry == null) {
            openApp()
            return
        }
        val res = entry.currentCode()
        if (res != null) {
            // 点一下 = 复制当前码，省掉一次进 App 的操作
            val cm = getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("验证码", res.code))
            updateTile()
        } else {
            openApp()
        }
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this, 0, intent, PendingIntent.FLAG_IMMUTABLE
                )
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun startAutoRefresh() {
        stopAutoRefresh()
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = s
        ticker = s.launch {
            while (true) {
                val now = System.currentTimeMillis()
                val period = 30_000L
                // 等到下一个周期边界，再多等 120ms 避开边界抖动
                val wait = period - (now % period) + 120L
                delay(wait)
                updateTile()
            }
        }
    }

    private fun stopAutoRefresh() {
        ticker?.cancel()
        ticker = null
        scope = null
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val entry = VaultSession.tileEntry(DisplayPrefs(this))

        tile.label = "钥枢"

        if (entry == null) {
            val unlocked = VaultSession.isUnlocked
            tile.state = Tile.STATE_INACTIVE
            tile.subtitle = if (unlocked) "无令牌" else "未解锁"
        } else {
            val res = entry.currentCode()
            tile.state = Tile.STATE_ACTIVE
            tile.subtitle = if (res != null) {
                val c = res.code
                // 3+3 分组，和 App 内保持一致
                if (c.length == 6) c.substring(0, 3) + " " + c.substring(3) else c
            } else {
                "密钥无效"
            }
        }
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_vault)
        tile.updateTile()
    }
}
