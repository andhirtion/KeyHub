package com.yg.keyhub.floatwin

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.yg.keyhub.data.TokenEntry

/**
 * 悬浮球的操作菜单（overlay window 实现）。
 *
 * ## 为什么不用 Dialog / AlertDialog
 *
 * 悬浮球本身是一个用 **applicationContext** 创建的 overlay window，
 * 它没有 Activity 的 window token。从这个上下文弹 Dialog，系统会拒绝挂载
 * （表现就是「点了长按什么都没出来」）。
 *
 * 解决办法是把菜单也做成 overlay window：
 *  - `TYPE_APPLICATION_OVERLAY` 与悬浮球同级；
 *  - `FLAG_WATCH_OUTSIDE_TOUCH` 实现「点外面关闭」；
 *  - 自己画卡片背景，保持与 App 一致的深靛紫描边风格。
 *
 * ## 两个菜单
 *
 *  - [showMainMenu]：复制 / 换个令牌 / 隐藏
 *  - [showEntryList]：列出全部动态码，点一条立刻切换
 */
object FloatMenu {

    private var menuView: View? = null
    private var menuCtx: Context? = null
    private val handler = Handler(Looper.getMainLooper())

    private val autoDismiss = Runnable { menuCtx?.let { dismiss(it) } }

    // ── 公共工具 ────────────────────────────────────────────

    fun toast(ctx: Context, msg: String) {
        handler.post { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() }
    }

    fun haptic(ctx: Context) {
        runCatching {
            val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v?.vibrate(
                    android.os.VibrationEffect.createOneShot(
                        26, android.os.VibrationEffect.DEFAULT_AMPLITUDE
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                v?.vibrate(26)
            }
        }
    }

    private fun dp(ctx: Context, v: Float): Int =
        (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

    /** 统一的卡片外观 */
    private fun card(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(ctx, 6f), dp(ctx, 8f), dp(ctx, 6f), dp(ctx, 8f))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, 18f).toFloat()
            setColor(0xFF1E1838.toInt())
            setStroke(dp(ctx, 1.2f), 0x55_8B5CF6)
        }
        elevation = dp(ctx, 12f).toFloat()
    }

    private fun title(ctx: Context, text: String): TextView = TextView(ctx).apply {
        this.text = text
        setTextColor(0xFF8B87A8.toInt())
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        setPadding(dp(ctx, 12f), dp(ctx, 4f), dp(ctx, 12f), dp(ctx, 8f))
    }

    private fun item(
        ctx: Context,
        label: String,
        danger: Boolean = false,
        onClick: () -> Unit
    ): TextView = TextView(ctx).apply {
        text = label
        setTextColor(if (danger) 0xFFFF5F6D.toInt() else Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        setPadding(dp(ctx, 12f), dp(ctx, 12f), dp(ctx, 16f), dp(ctx, 12f))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun show(
        ctx: Context,
        view: View,
        widthDp: Float,
        maxHeightDp: Float,
        autoDismissMs: Long
    ) {
        dismiss(ctx)
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return

        val lp = WindowManager.LayoutParams(
            dp(ctx, widthDp),
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            y = -dp(ctx, 50f)
        }

        // 点菜单外面关闭
        view.setOnTouchListener { v, ev ->
            if (ev.actionMasked == android.view.MotionEvent.ACTION_OUTSIDE) {
                dismiss(ctx); true
            } else {
                v.performClick(); false
            }
        }

        runCatching { wm.addView(view, lp) }
        menuView = view
        menuCtx = ctx

        if (autoDismissMs > 0) {
            handler.postDelayed(autoDismiss, autoDismissMs)
        }
    }

    fun dismiss(ctx: Context) {
        handler.removeCallbacks(autoDismiss)
        menuView?.let { v ->
            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            runCatching { wm?.removeView(v) }
        }
        menuView = null
        menuCtx = null
    }

    // ── 主菜单 ──────────────────────────────────────────────

    fun showMainMenu(
        context: Context,
        entry: TokenEntry?,
        onCopy: () -> Unit,
        onPick: () -> Unit,
        onHide: () -> Unit
    ) {
        val ctx = context
        val box = card(ctx)

        val name = entry?.let { it.name.ifBlank { it.platform.label } } ?: "未解锁"
        box.addView(title(ctx, name))

        box.addView(item(ctx, "复制验证码") {
            dismiss(ctx); haptic(ctx); onCopy()
        })
        box.addView(item(ctx, "换个令牌") {
            dismiss(ctx); onPick()
        })
        box.addView(item(ctx, "隐藏悬浮球", danger = true) {
            dismiss(ctx); onHide()
        })

        show(ctx, box, widthDp = 180f, maxHeightDp = 0f, autoDismissMs = 5000)
    }

    // ── 条目列表 ────────────────────────────────────────────

    /**
     * 列出所有动态码，点一条立刻切换。
     *
     * 用 ScrollView 包着，条目多了可以滚；最多显示约 6 行高度。
     */
    fun showEntryList(
        context: Context,
        entries: List<TokenEntry>,
        currentId: String?,
        onPick: (TokenEntry) -> Unit
    ) {
        val ctx = context
        val box = card(ctx)
        box.addView(title(ctx, "显示哪个令牌"))

        val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        entries.forEach { e ->
            val isCurrent = e.id == currentId
            val label = buildString {
                if (isCurrent) append("✓  ") else append("　  ")
                append(e.name.ifBlank { e.platform.label })
                if (e.favorite) append("  · 收藏")
            }
            val tv = item(ctx, label) {
                dismiss(ctx)
                haptic(ctx)
                onPick(e)
            }
            // 当前项用主题色标出
            if (isCurrent) tv.setTextColor(0xCC_8B5CF6.toInt())
            list.addView(tv)
        }

        val scroll = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = true
            addView(list)
        }
        box.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                // 超过 6 条约 320dp，再高就滚动
                if (entries.size > 6) height = dp(ctx, 320f)
            }
        )

        box.addView(item(ctx, "取消", danger = false) { dismiss(ctx) })

        show(ctx, box, widthDp = 220f, maxHeightDp = 0f, autoDismissMs = 8000)
    }
}
