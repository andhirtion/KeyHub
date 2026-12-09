package com.yg.keyhub.floatwin

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import com.yg.keyhub.data.EntryType
import com.yg.keyhub.data.VaultSession
import kotlin.math.abs

/**
 * 悬浮球：把当前验证码钉在屏幕边上，任何 App 上方都看得到。
 *
 * ## 为什么做这个
 * 验证码最烦的场景是「正在登录某个网页 / App，要切出去找码再切回来」。
 * 悬浮球把这个来回去掉：码就在屏幕边缘，点一下复制，不用离开当前页面。
 * 这也是替代 Google Authenticator 的最后一块拼图 ——
 * 磁贴解决「下拉就能看」，悬浮球解决「不离开当前界面就能看」。
 *
 * ## 交互设计
 *  - **拖动**：按住可任意移动，松手自动吸附到最近的左右边缘（避免挡住内容）；
 *  - **单击**：复制当前码，球体闪一下表示成功；
 *  - **长按**：隐藏悬浮球；
 *  - 换码瞬间（每 30 秒）自动刷新数字，并且有极轻的缩放反馈。
 *
 * ## 权限
 * 需要 `SYSTEM_ALERT_WINDOW`（悬浮窗）。Android 8+ 必须由用户手动授权，
 * 所以入口放在设置里，点击时先检查 `Settings.canDrawOverlays`，
 * 未授权就跳到系统授权页 —— 不给就直接提示，不做绕过。
 *
 * ## 隐私
 * 悬浮球显示的是**码本身**，不显示条目名与账号。
 * 未解锁时球体变灰并显示「🔒」，不泄露任何信息；锁定后自动收起。
 */
class FloatingCodeWindow(private val context: Context) {

    private val wm: WindowManager? =
        context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private var root: FrameLayout? = null
    private var label: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var showing = false

    /** 拖动状态 */
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var dragging = false

    companion object {
        /** 全局单例：避免重复 addView 导致 WindowLeaked */
        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var instance: FloatingCodeWindow? = null

        fun get(context: Context): FloatingCodeWindow =
            instance ?: synchronized(this) {
                instance ?: FloatingCodeWindow(context.applicationContext).also { instance = it }
            }

        /** 当前系统是否已授予悬浮窗权限 */
        fun canDraw(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Settings.canDrawOverlays(context)
            } else true
    }

    val isShowing: Boolean get() = showing

    /**
     * 显示悬浮球。
     * 调用前请自行确认 [canDraw] 为 true。
     */
    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (showing || wm == null) return

        val density = context.resources.displayMetrics.density
        val sizePx = (64 * density).toInt()

        val container = FrameLayout(context)
        val text = TextView(context).apply {
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 15f
            isSingleLine = true
            // 等宽数字，换码时不抖动
            typeface = android.graphics.Typeface.MONOSPACE
            letterSpacing = 0.02f
        }
        container.addView(
            text,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val lp = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // 首次出现在右侧中间偏上，避开状态栏与导航
            x = context.resources.displayMetrics.widthPixels - sizePx - (12 * density).toInt()
            y = (context.resources.displayMetrics.heightPixels * 0.32f).toInt()
        }

        container.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    startX = lp.x
                    startY = lp.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (!dragging && (abs(dx) > 8 * density || abs(dy) > 8 * density)) {
                        dragging = true
                    }
                    if (dragging) {
                        lp.x = (startX + dx).toInt()
                        lp.y = (startY + dy).toInt()
                        runCatching { wm?.updateViewLayout(container, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        snapToEdge(lp, sizePx)
                        runCatching { wm?.updateViewLayout(container, lp) }
                        // 顺手记住位置，下次打开还在原处
                        savePos(lp.x, lp.y)
                    } else {
                        onTap()
                    }
                    true
                }
                else -> false
            }
        }

        container.setOnLongClickListener {
            hide()
            true
        }

        root = container
        label = text
        params = lp
        showing = true

        runCatching { wm?.addView(container, lp) }

        // 恢复上次位置
        loadPos()?.let { (x, y) -> lp.x = x; lp.y = y; runCatching { wm?.updateViewLayout(container, lp) } }

        refresh()
    }

    fun hide() {
        if (!showing) return
        runCatching { wm?.removeView(root) }
        root = null
        label = null
        showing = false
    }

    /** 解锁状态或条目变化时刷新内容 */
    fun refresh() {
        val tv = label ?: return
        val entry = VaultSession.tileEntry()
        val res = entry?.currentCode()

        if (entry != null && res != null) {
            val c = res.code
            tv.text = if (c.length == 6) c.substring(0, 3) + " " + c.substring(3) else c
            tv.textSize = if (c.length > 6) 13f else 14.5f
            tv.background = bubbleDrawable(
                fill = 0xF2_1E1838.toInt(),
                stroke = 0x66_8B5CF6,
                urgent = res.progress <= 0.16f
            )
            tv.setTextColor(Color.WHITE)
        } else {
            tv.text = if (VaultSession.isUnlocked) "无令牌" else "🔒"
            tv.textSize = if (VaultSession.isUnlocked) 10f else 18f
            tv.background = bubbleDrawable(0xF2_14161C.toInt(), 0x33_FFFFFF, false)
            tv.setTextColor(0xFF9BA3B0.toInt())
        }
    }

    private fun bubbleDrawable(fill: Int, stroke: Int, urgent: Boolean): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(fill)
            // 临近换码时描边转红，给一个「快过期」的提醒
            setStroke((1.6f * context.resources.displayMetrics.density).toInt(),
                if (urgent) 0xCC_FF5F6D.toInt() else stroke)
        }

    /** 松手后吸附到最近的左右边缘 */
    private fun snapToEdge(lp: WindowManager.LayoutParams, sizePx: Int) {
        val density = context.resources.displayMetrics.density
        val screenW = context.resources.displayMetrics.widthPixels
        val margin = (8 * density).toInt()
        lp.x = if (lp.x + sizePx / 2 < screenW / 2) margin else screenW - sizePx - margin
        // 别贴出上下边
        val minY = (40 * density).toInt()
        val maxY = context.resources.displayMetrics.heightPixels - sizePx - (80 * density).toInt()
        lp.y = lp.y.coerceIn(minY, maxY.coerceAtLeast(minY))
    }

    private fun onTap() {
        val entry = VaultSession.tileEntry() ?: run {
            openApp()
            return
        }
        val res = entry.currentCode() ?: run { openApp(); return }
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        cm?.setPrimaryClip(android.content.ClipData.newPlainText("验证码", res.code))
        // 轻微视觉确认：短暂变亮
        label?.alpha = 0.45f
        label?.animate()?.alpha(1f)?.setDuration(220)?.start()
    }

    private fun openApp() {
        val i = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(i) }
    }

    private fun prefs() = context.getSharedPreferences("keyhub_float", Context.MODE_PRIVATE)

    private fun savePos(x: Int, y: Int) {
        prefs().edit().putInt("x", x).putInt("y", y).putBoolean("shown", true).apply()
    }

    private fun loadPos(): Pair<Int, Int>? {
        val p = prefs()
        if (!p.getBoolean("shown", false)) return null
        return p.getInt("x", -1) to p.getInt("y", -1)
    }

    /** 用户上次是否开着悬浮球（App 重启后自动恢复） */
    fun wasEnabled(): Boolean = prefs().getBoolean("enabled", false)

    fun setEnabled(on: Boolean) {
        prefs().edit().putBoolean("enabled", on).apply()
    }

    /** 导出给设置页用：挡住其它模块直接读 prefs */
    fun prefsHolder(): android.content.SharedPreferences = prefs()
}
