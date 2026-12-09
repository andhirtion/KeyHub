package com.yg.keyhub.floatwin

import android.annotation.SuppressLint
import android.app.AlertDialog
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.yg.keyhub.data.DisplayPrefs
import com.yg.keyhub.data.EntryType
import com.yg.keyhub.data.VaultSession
import com.yg.keyhub.ui.theme.Brand
import com.yg.keyhub.util.IconStore
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 悬浮球：把当前验证码钉在屏幕边上，任何 App 上方都看得到。
 *
 * ## 外观（按用户反馈重做）
 *
 * 结构：**[品牌图标] + [验证码]**，下方小字显示条目名。
 *
 * 品牌图标直接复用 App 内 `BrandTile` 的同一套资源：
 *  - 条目自己传过图标（相册 / 联网抓取）→ 用那张图
 *  - 否则用平台内置矢量图标（Google 四色 G、GitHub 猫、Steam、自定义钥匙）
 * 这样悬浮球上的图标和列表里的图标**完全一致**，不会出现两套视觉。
 *
 * ## 交互
 *
 * | 动作 | 行为 |
 * |---|---|
 * | 单击 | 复制当前码 |
 * | 拖动 | 移动；拖到下方 ✕ 区域松手即隐藏 |
 * | 长按 | 弹出菜单（复制 / 换个令牌 / 隐藏） |
 *
 * 「换个令牌」是**即时切换**：弹出的列表里点任意一条，悬浮球立刻换成那条，
 * 同时写进 DisplayPrefs（固定模式），下次还是它。不需要进 App 设置。
 */
class FloatingCodeWindow(private val context: Context) {

    private val wm: WindowManager? =
        context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private var root: FrameLayout? = null
    private var bubble: LinearLayout? = null
    private var iconView: ImageView? = null
    private var codeView: TextView? = null
    private var nameView: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var showing = false

    private var killZone: View? = null
    private var killParams: WindowManager.LayoutParams? = null

    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var dragging = false
    private var longPressFired = false
    private var downAt = 0L

    /**
     * 验证码刷新定时器。
     *
     * TOTP 每 30 秒换码，悬浮球必须自己跟着换 —— 否则用户看到的是一串**过期的码**，
     * 复制出去会登录失败。这是之前漏掉的关键一环。
     *
     * 实现用「对齐周期边界」而不是「每 500ms 轮询」：
     * 算出距离下一个 30 秒整数倍还有多久，到点刷一次。这样
     *  - 只在换码瞬间刷新，几乎不耗电；
     *  - 换码与系统时钟严格同步，不会慢半拍。
     *
     * 悬浮球隐藏时必须 cancel，否则会留下一个永远跑着的 Handler。
     */
    private val refreshTicker = object : Runnable {
        override fun run() {
            if (!showing) return
            refresh()
            scheduleNextRefresh()
        }
    }

    private fun scheduleNextRefresh() {
        root?.removeCallbacks(refreshTicker)
        val period = currentPeriodMs()
        val now = System.currentTimeMillis()
        // 多等 80ms，确保跨过边界后取到的是新码
        val wait = period - (now % period) + 80L
        root?.postDelayed(refreshTicker, wait)
    }

    private fun stopRefreshTicker() {
        root?.removeCallbacks(refreshTicker)
    }

    /** 当前条目的周期；没有条目时退回 30 秒 */
    private fun currentPeriodMs(): Long {
        val e = currentEntry()
        val sec = e?.period ?: 30
        return (if (sec in 1..3600) sec else 30) * 1000L
    }

    private val density: Float get() = context.resources.displayMetrics.density
    private fun dp(v: Float): Int = (v * density + 0.5f).toInt()

    companion object {
        private const val LONG_PRESS_MS = 460L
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
            // 必须 WRAP_CONTENT：写死宽度会把 6 位码裁掉
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // 先放到屏幕右边缘外侧，等 onLayout 量到真实宽度后再贴边
            x = 0
            y = (context.resources.displayMetrics.heightPixels * 0.30f).toInt()
        }

        box.setOnTouchListener { _, ev -> onTouch(ev, lp) }

        // 量出真实宽高后再定位，避免「估算宽度不准导致码被裁」
        box.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(
                v: View, l: Int, t: Int, r: Int, b: Int,
                ol: Int, ot: Int, or: Int, ob: Int
            ) {
                if (r - l <= 0) return
                v.removeOnLayoutChangeListener(this)
                val dm = context.resources.displayMetrics
                val saved = loadPos()
                if (saved != null) {
                    lp.x = saved.first.coerceIn(0, (dm.widthPixels - (r - l)).coerceAtLeast(0))
                    lp.y = saved.second.coerceIn(dp(40f), (dm.heightPixels - (b - t)).coerceAtLeast(dp(40f)))
                } else {
                    lp.x = dm.widthPixels - (r - l) - dp(6f)
                }
                runCatching { wm?.updateViewLayout(box, lp) }
            }
        })

        root = box
        bubble = cap
        params = lp
        showing = true

        runCatching { wm?.addView(box, lp) }

        refresh()
        // 启动换码跟随：到下一个 30 秒边界自动刷新
        scheduleNextRefresh()
    }

    fun hide() {
        if (!showing) return
        // 先停定时器，否则 root 置空后 Handler 里还挂着回调
        stopRefreshTicker()
        hideKillZone()
        runCatching { wm?.removeView(root) }
        root = null
        bubble = null
        iconView = null
        codeView = null
        nameView = null
        showing = false
    }

    // ── 构建胶囊：[图标] [码] / [名称] ──────────────────────

    private fun buildBubble(): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f), dp(8f), dp(14f), dp(8f))
        }

        // 品牌图标（圆角方块，和列表里一致）
        val icon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        row.addView(
            icon,
            LinearLayout.LayoutParams(dp(30f), dp(30f)).apply { marginEnd = dp(9f) }
        )

        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        val code = TextView(context).apply {
            setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            letterSpacing = 0.03f
            isSingleLine = true
        }
        col.addView(code)

        val name = TextView(context).apply {
            setTextColor(0x99_A8A0C8.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            isSingleLine = true
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        col.addView(name, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(1f) })

        row.addView(col)

        iconView = icon
        codeView = code
        nameView = name
        return row
    }

    /** 胶囊皮肤：深靛底 + 品牌色描边 */
    private fun applySkin(urgent: Boolean) {
        val cap = bubble ?: return
        val accent = if (urgent) 0xFFFF5F6D.toInt() else Brand.ACCENT

        cap.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(24f).toFloat()
            setColor(0xF2_1A1430.toInt())
            setStroke(dp(1.4f), accent and 0x55FFFFFF)
        }
        cap.elevation = dp(7f).toFloat()
    }

    // ── 触摸 ────────────────────────────────────────────────

    private fun onTouch(ev: MotionEvent, lp: WindowManager.LayoutParams): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX; downY = ev.rawY
                startX = lp.x; startY = lp.y
                dragging = false
                longPressFired = false
                downAt = System.currentTimeMillis()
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
                        FloatMenu.haptic(context)
                        setEnabled(false)
                        hide()
                        FloatMenu.toast(context, "悬浮球已隐藏")
                        return true
                    }
                    snapToEdge(lp)
                    runCatching { wm?.updateViewLayout(root, lp) }
                    savePos(lp.x, lp.y)
                } else if (!longPressFired) {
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
            FloatMenu.haptic(context)
            showMenu()
        }
    }

    // ── 长按菜单 ────────────────────────────────────────────
    //
    // ⚠️ 这里不能用 AlertDialog：
    // 本类是 applicationContext 构造的 overlay window，
    // 没有 Activity 的 window token，Dialog 弹出来会被系统拒绝（日志里是
    // BadTokenException / 直接静默不显示）。这正是「长按没菜单」的原因。
    //
    // 所以两个菜单（主菜单 / 条目列表）都由 FloatMenu 以 overlay window 实现。

    private fun showMenu() {
        FloatMenu.showMainMenu(
            context = context,
            entry = currentEntry(),
            onCopy = { doCopy() },
            onPick = { showEntryPicker() },
            onHide = {
                setEnabled(false)
                hide()
            }
        )
    }

    /**
     * 换令牌：列出所有动态码，点一条**立刻生效**。
     *
     * 同样走 overlay 菜单，不用 Dialog —— 原因同上。
     */
    private fun showEntryPicker() {
        val entries = VaultSession.entries.filter {
            it.type == EntryType.CODE && it.secret.isNotBlank()
        }
        if (entries.isEmpty()) {
            FloatMenu.toast(context, "没有可选的动态码")
            return
        }

        val prefs = DisplayPrefs(context)
        val currentId = VaultSession.tileEntry(prefs)?.id

        FloatMenu.showEntryList(
            context = context,
            entries = entries,
            currentId = currentId,
            onPick = { picked ->
                // 立刻生效：写成「固定这一条」+ 刷新胶囊
                prefs.pinnedId = picked.id
                prefs.mode = DisplayPrefs.Mode.PINNED
                refresh()
                // 不同条目周期可能不同（15/30/60 秒），重排刷新点
                scheduleNextRefresh()
                FloatMenu.toast(
                    context,
                    "已切换为 ${picked.name.ifBlank { picked.platform.label }}"
                )
                // 通知栏同步换
                runCatching { CodeNotificationService.start(context) }
            }
        )
    }

    private fun doCopy() {
        val entry = currentEntry()
        val res = entry?.currentCode()
        if (res == null) {
            openApp(); return
        }
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        cm?.setPrimaryClip(android.content.ClipData.newPlainText("验证码", res.code))

        FloatMenu.haptic(context)
        bubble?.animate()
            ?.scaleX(0.93f)?.scaleY(0.93f)?.setDuration(90)
            ?.withEndAction {
                bubble?.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(140)?.start()
            }?.start()
        FloatMenu.toast(context, "已复制 ${res.code}")
    }

    // ── 关闭区 ──────────────────────────────────────────────

    private fun showKillZone() {
        if (killZone != null || wm == null) return
        val v = TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xD9_1A1430.toInt())
                setStroke(dp(1.5f), 0xFFFF5F6D.toInt())
            }
            elevation = dp(8f).toFloat()
        }
        val lp = WindowManager.LayoutParams(
            dp(60f), dp(60f),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(100f)
        }
        killZone = v
        killParams = lp
        runCatching { wm?.addView(v, lp) }
        v.alpha = 0f
        v.animate().alpha(1f).setDuration(140).start()
    }

    private fun hideKillZone() {
        killZone?.let { runCatching { wm?.removeView(it) } }
        killZone = null
        killParams = null
    }

    private fun isOverKillZone(lp: WindowManager.LayoutParams): Boolean {
        killParams ?: return false
        val size = dp(60f)
        val dm = context.resources.displayMetrics
        // 关闭区位置：底部居中，距底 100dp
        val kx = (dm.widthPixels - size) / 2
        val ky = dm.heightPixels - size - dp(100f)

        val cx = lp.x + dp(45f)
        val cy = lp.y + dp(23f)

        return abs(cx - (kx + size / 2)) < size && abs(cy - (ky + size / 2)) < size
    }

    private fun highlightKillZone(over: Boolean) {
        val s = if (over) 1.2f else 1f
        killZone?.animate()?.scaleX(s)?.scaleY(s)?.setDuration(110)?.start()
    }

    // ── 刷新：图标 + 码 + 名称 ──────────────────────────────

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
                when {
                    c.length >= 8 -> 14f
                    c.length == 5 -> 17f
                    else -> 16f
                }
            )
            nameView?.let {
                it.text = entry.name.ifBlank { entry.platform.label }
                it.visibility = if (prefs.hideName) View.GONE else View.VISIBLE
            }
            applySkin(urgent = res.progress <= 0.16f)
            bindBrandIcon(entry)
        } else {
            tv.text = if (VaultSession.isUnlocked) "无令牌" else "已锁定"
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            nameView?.visibility = View.GONE
            applySkin(urgent = false)
            // 未解锁：显示 App 自己的钥匙图标
            iconView?.setImageResource(com.yg.keyhub.R.drawable.ic_brand_custom)
            iconView?.setColorFilter(Brand.ACCENT)
        }
    }

    /**
     * 把条目的品牌图标画到胶囊左侧。
     *
     * 优先级：条目自定义图标（相册/联网） > 平台内置矢量图标。
     * 与 App 内 `BrandTile` 用的是同一套资源与同样的取舍，
     * 所以列表里长什么样，悬浮球上就长什么样。
     */
    private fun bindBrandIcon(entry: com.yg.keyhub.data.TokenEntry) {
        val iv = iconView ?: return

        // 1) 条目自己传过图标
        if (entry.iconPath.isNotBlank()) {
            val bmp = IconStore.loadIcon(context, entry.iconPath)
            if (bmp != null) {
                iv.clearColorFilter()
                iv.setImageBitmap(bmp)
                iv.scaleType = ImageView.ScaleType.FIT_CENTER
                return
            }
        }

        // 2) 平台内置图标
        val platform = entry.platform
        iv.setImageResource(platform.icon)
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        // 官方配色图标（Google 四色 / Microsoft）不染色，其余按平台前景色
        if (platform.colored) {
            iv.clearColorFilter()
        } else {
            iv.setColorFilter(platform.fgColor.toInt())
        }
    }

    private fun currentEntry() = VaultSession.tileEntry(DisplayPrefs(context))

    // ── 位置 ────────────────────────────────────────────────

    private fun snapToEdge(lp: WindowManager.LayoutParams) {
        val dm = context.resources.displayMetrics
        val margin = dp(6f)
        val estW = dp(130f)
        lp.x = if (lp.x + estW / 2 < dm.widthPixels / 2) margin
        else dm.widthPixels - estW - margin
        lp.y = lp.y.coerceIn(dp(40f), (dm.heightPixels - dp(120f)).coerceAtLeast(dp(40f)))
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
