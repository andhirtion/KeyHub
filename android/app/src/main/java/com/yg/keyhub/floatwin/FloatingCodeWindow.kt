package com.yg.keyhub.floatwin

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.yg.keyhub.data.DisplayPrefs
import com.yg.keyhub.data.VaultSession
import com.yg.keyhub.ui.theme.Brand
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 悬浮球：把当前验证码钉在屏幕边上，任何 App 上方都看得到。
 *
 * ## UI 设计（v2 重做）
 *
 * 上一版的问题：纯黑圆 + 白字，像一个系统调试浮层，和 App 内精致的设计语言完全脱节。
 *
 * 这一版对齐 App 内的视觉：
 *  - **胶囊形**：验证码是 6 位数字，圆形放不下，胶囊天然适配；
 *  - **深靛底 + 紫青渐变描边**，和 App 主色一致；
 *  - **两行结构**：上行 6 位码（等宽粗体），下行条目名（极小、半透明）；
 *  - **左侧状态点**：颜色随剩余时间从紫渐变到红，用颜色代替数字倒计时；
 *  - **微光晕**：胶囊外圈一层极淡的紫光，让它「浮」在任意背景上都读得清。
 *
 * ## 交互（三个动作，都有明确反馈）
 *
 * | 动作 | 行为 |
 * |---|---|
 * | 单击 | 复制当前码，胶囊闪一下 + 触感反馈 |
 * | 拖动 | 移动；**拖到屏幕下方中央的 ✕ 区域松手即删除** |
 * | 长按 | 弹出菜单：复制 / 切换条目 / 隐藏 |
 *
 * 长按之前不可用，是因为 `onTouch` 在 ACTION_DOWN 就返回 true 把事件吞了。
 * 这一版改为**自己判定长按**（500ms 内没有移动且未抬起），与拖动彻底解耦。
 */
class FloatingCodeWindow(private val context: Context) {

    private val wm: WindowManager? =
        context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private var root: FrameLayout? = null
    private var bubble: LinearLayout? = null
    private var codeView: TextView? = null
    private var nameView: TextView? = null
    private var dot: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var showing = false

    /** 关闭区（拖动时才显示） */
    private var killZone: View? = null
    private var killParams: WindowManager.LayoutParams? = null

    /** 长按 / 拖动的判定状态 */
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var dragging = false
    private var longPressFired = false
    private var downAt = 0L

    private val density: Float get() = context.resources.displayMetrics.density

    /** dp -> px，显式返回 Int，避免 setPadding 解析到 Float 重载 */
    private fun dp(v: Float): Int = (v * density + 0.5f).toInt()

    companion object {
        private const val LONG_PRESS_MS = 480L
        private const val DRAG_SLOP_DP = 6f

        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var instance: FloatingCodeWindow? = null

        fun get(context: Context): FloatingCodeWindow =
            instance ?: synchronized(this) {
                instance ?: FloatingCodeWindow(context.applicationContext).also { instance = it }
            }

        fun canDraw(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Settings.canDrawOverlays(context)
            } else true
    }

    val isShowing: Boolean get() = showing

    // ── 显示 / 隐藏 ─────────────────────────────────────────

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (showing || wm == null) return

        val box = FrameLayout(context)
        val cap = buildBubble()
        box.addView(cap)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = context.resources.displayMetrics.widthPixels - dp(120f)
            y = (context.resources.displayMetrics.heightPixels * 0.30f).toInt()
        }

        box.setOnTouchListener { _, ev -> onTouch(ev, lp) }

        root = box
        bubble = cap
        params = lp
        showing = true

        runCatching { wm?.addView(box, lp) }

        // 恢复上次位置；没有就贴右侧
        loadPos()?.let { (x, y) ->
            lp.x = x.coerceIn(dp(4f), context.resources.displayMetrics.widthPixels - dp(60f))
            lp.y = y.coerceIn(dp(40f), context.resources.displayMetrics.heightPixels - dp(120f))
            runCatching { wm?.updateViewLayout(box, lp) }
        }

        refresh()
    }

    fun hide() {
        if (!showing) return
        hideKillZone()
        runCatching { wm?.removeView(root) }
        root = null
        bubble = null
        codeView = null
        nameView = null
        dot = null
        showing = false
    }

    // ── 外观构建 ────────────────────────────────────────────

    /** 胶囊本体：左侧状态点 + 两行文字 */
    private fun buildBubble(): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13f), dp(9f), dp(15f), dp(9f))
        }

        // 左侧状态点：颜色代表剩余时间
        val d = View(context)
        row.addView(
            d,
            LinearLayout.LayoutParams(dp(7f), dp(7f)).apply { marginEnd = dp(9f) }
        )

        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val code = TextView(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(Color.WHITE)
            // 等宽 + 略紧字距，数字跳动时不抖
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            letterSpacing = 0.03f
            isSingleLine = true
        }
        col.addView(code)

        val name = TextView(context).apply {
            setTextColor(0x99_A8A0C8.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            isSingleLine = true
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        col.addView(name, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(1f) })

        row.addView(col)

        dot = d
        codeView = code
        nameView = name
        return row
    }

    /**
     * 胶囊背景：深靛实心 + 1px 渐变描边 + 外圈柔光。
     *
     * 用 layer-list 模拟「光晕」，避免 attr 动画开销：
     * 外层是半透明放大一圈的圆角矩形，内层是实心胶囊。
     */
    private fun applyBubbleSkin(urgent: Boolean, level: Float) {
        val cap = bubble ?: return

        val accent = when {
            urgent -> 0xFF5F6D.toInt()      // 快过期：红
            level < 0.35f -> 0xFFB020.toInt() // 偏少：橙
            else -> Brand.ACCENT            // 正常：紫
        }

        val skin = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(22f).toFloat()
            setColor(0xF2_1A1430.toInt())
            setStroke(dp(1.2f), accent and 0x66FFFFFF)
        }
        cap.background = skin
        // 外层柔光靠 elevation 阴影，颜色跟随主题
        cap.elevation = dp(6f).toFloat()

        (dot?.background as? GradientDrawable)?.setColor(accent)
            ?: run {
                dot?.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(accent)
                }
            }
    }

    // ── 触摸：单击 / 拖动 / 长按 三态解耦 ────────────────────

    private fun onTouch(ev: MotionEvent, lp: WindowManager.LayoutParams): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                startX = lp.x
                startY = lp.y
                dragging = false
                longPressFired = false
                downAt = System.currentTimeMillis()

                // 没有移动且超过阈值 -> 长按
                root?.postDelayed(longPressCheck, LONG_PRESS_MS)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = ev.rawX - downX
                val dy = ev.rawY - downY

                if (!dragging && hypot(dx.toDouble(), dy.toDouble()) > dp(DRAG_SLOP_DP)) {
                    dragging = true
                    longPressFired = false
                    root?.removeCallbacks(longPressCheck)
                    showKillZone()
                    bubble?.alpha = 0.88f
                }

                if (dragging) {
                    lp.x = (startX + dx).toInt()
                    lp.y = (startY + dy).toInt()
                    runCatching { wm?.updateViewLayout(root, lp) }
                    // 靠近关闭区时高亮它
                    highlightKillZone(isOverKillZone(lp))
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                root?.removeCallbacks(longPressCheck)

                if (dragging) {
                    val overKill = isOverKillZone(lp)
                    hideKillZone()
                    bubble?.alpha = 1f

                    if (overKill) {
                        // 拖到 ✕ 上松手 = 删除悬浮球
                        com.yg.keyhub.floatwin.FloatMenu.haptic(context)
                        setEnabled(false)
                        hide()
                        com.yg.keyhub.floatwin.FloatMenu.toast(context, "悬浮球已隐藏")
                        return true
                    }

                    snapToEdge(lp)
                    runCatching { wm?.updateViewLayout(root, lp) }
                    savePos(lp.x, lp.y)
                } else if (!longPressFired) {
                    // 短按且未触发长按 -> 复制
                    doCopy()
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                root?.removeCallbacks(longPressCheck)
                hideKillZone()
                bubble?.alpha = 1f
                dragging = false
                return true
            }
        }
        return false
    }

    private val longPressCheck = Runnable {
        if (!dragging && System.currentTimeMillis() - downAt >= LONG_PRESS_MS - 30) {
            longPressFired = true
            com.yg.keyhub.floatwin.FloatMenu.haptic(context)
            onLongPress()
        }
    }

    /** 长按：弹出操作菜单 */
    private fun onLongPress() {
        val entry = currentEntry()
        com.yg.keyhub.floatwin.FloatMenu.show(context, entry, object :
            com.yg.keyhub.floatwin.FloatMenu.Callback {
            override fun onCopy() = doCopy()
            override fun onPickEntry() = openApp()
            override fun onHide() {
                setEnabled(false)
                hide()
            }
        })
    }

    private fun doCopy() {
        val entry = currentEntry()
        val res = entry?.currentCode()
        if (res == null) {
            openApp()
            return
        }
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        cm?.setPrimaryClip(android.content.ClipData.newPlainText("验证码", res.code))

        com.yg.keyhub.floatwin.FloatMenu.haptic(context)
        // 视觉确认：快速缩一下再回弹
        bubble?.animate()
            ?.scaleX(0.92f)?.scaleY(0.92f)?.setDuration(90)
            ?.withEndAction {
                bubble?.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(140)?.start()
            }?.start()

        // Toast 走系统短提示，贴着底部，不挡视线
        com.yg.keyhub.floatwin.FloatMenu.toast(context, "已复制 ${res.code}")
    }

    // ── 关闭区 ──────────────────────────────────────────────

    private fun showKillZone() {
        if (killZone != null || wm == null) return
        val v = buildKillZone()
        val lp = WindowManager.LayoutParams(
            dp(62f), dp(62f),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(96f)
        }
        killZone = v
        killParams = lp
        runCatching { wm?.addView(v, lp) }
        v.alpha = 0f
        v.animate().alpha(1f).setDuration(140).start()
    }

    private fun buildKillZone(): View {
        val t = TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xD9_1A1430.toInt())
                setStroke(dp(1.5f), 0xFF5F6D.toInt())
            }
            elevation = dp(8f).toFloat()
        }
        return t
    }

    private fun hideKillZone() {
        killZone?.let { v ->
            runCatching { wm?.removeView(v) }
        }
        killZone = null
        killParams = null
    }

    /** 悬浮球是否压在关闭区上 */
    private fun isOverKillZone(lp: WindowManager.LayoutParams): Boolean {
        val kp = killParams ?: return false
        val size = dp(62f)
        val dm = context.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels

        val kx = (w - size) / 2
        val ky = h - size - dp(96f) - dp(62f)   // 关闭区顶部（大致）

        val cx = lp.x + dp(40f)
        val cy = lp.y + dp(24f)

        return abs(cx - (kx + size / 2)) < size && abs(cy - (ky + size / 2)) < size
    }

    private fun highlightKillZone(over: Boolean) {
        killZone?.animate()?.scaleX(if (over) 1.18f else 1f)
            ?.scaleY(if (over) 1.18f else 1f)?.setDuration(110)?.start()
    }

    // ── 刷新 ────────────────────────────────────────────────

    fun refresh() {
        val tv = codeView ?: return
        val prefs = DisplayPrefs(context)
        val entry = VaultSession.tileEntry(prefs)
        val res = entry?.currentCode()

        if (entry != null && res != null) {
            val c = res.code
            tv.text = if (c.length == 6) "${c.substring(0, 3)} ${c.substring(3)}" else c
            tv.setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                if (c.length >= 8) 15f else if (c.length == 5) 18f else 17f
            )
            nameView?.let { nv ->
                nv.text = entry.name.ifBlank { entry.platform.label }
                nv.visibility = if (prefs.hideName) View.GONE else View.VISIBLE
            }
            applyBubbleSkin(
                urgent = res.progress <= 0.16f,
                level = res.progress
            )
            root?.visibility = View.VISIBLE
        } else {
            tv.text = if (VaultSession.isUnlocked) "无令牌" else "🔒 已锁定"
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (VaultSession.isUnlocked) 12f else 11f)
            nameView?.visibility = View.GONE
            applyBubbleSkin(urgent = false, level = 1f)
        }
    }

    private fun currentEntry() = VaultSession.tileEntry(DisplayPrefs(context))

    // ── 位置与吸附 ──────────────────────────────────────────

    /** 松手吸附到最近的左右边缘 */
    private fun snapToEdge(lp: WindowManager.LayoutParams) {
        val dm = context.resources.displayMetrics
        val margin = dp(6f)
        val estW = dp(112f)
        lp.x = if (lp.x + estW / 2 < dm.widthPixels / 2) margin
        else dm.widthPixels - estW - margin

        lp.y = lp.y.coerceIn(
            dp(40f),
            (dm.heightPixels - dp(120f)).coerceAtLeast(dp(40f))
        )
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE

    private fun openApp() {
        val i = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(i) }
    }

    // ── 持久化 ──────────────────────────────────────────────

    private fun prefs() = context.getSharedPreferences("keyhub_float", Context.MODE_PRIVATE)

    private fun savePos(x: Int, y: Int) {
        prefs().edit().putInt("x", x).putInt("y", y).putBoolean("shown", true).apply()
    }

    private fun loadPos(): Pair<Int, Int>? {
        val p = prefs()
        if (!p.getBoolean("shown", false)) return null
        return p.getInt("x", -1) to p.getInt("y", -1)
    }

    fun wasEnabled(): Boolean = prefs().getBoolean("enabled", false)

    fun setEnabled(on: Boolean) {
        prefs().edit().putBoolean("enabled", on).apply()
    }
}
