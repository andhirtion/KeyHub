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
import android.widget.TextView
import android.widget.Toast
import com.yg.keyhub.data.DisplayPrefs
import com.yg.keyhub.data.TokenEntry

/**
 * 悬浮球长按弹出的操作菜单。
 *
 * 为什么不用 AlertDialog / PopupMenu：
 * 悬浮球本身是一个 overlay window，从 overlay 里弹 Dialog 需要 Activity 上下文，
 * 在别的 App 上方是弹不出来的。所以这里自己造一个 overlay window 当菜单，
 * 用 `FLAG_WATCH_OUTSIDE_TOUCH` 实现点外部关闭。
 *
 * 菜单只放三个动作，都是高频的：
 *  1. 复制验证码
 *  2. 切换显示条目（跳到 App 里选）
 *  3. 隐藏悬浮球
 */
object FloatMenu {

    interface Callback {
        fun onCopy()
        fun onPickEntry()
        fun onHide()
    }

    private var menuView: View? = null
    private var menuParams: WindowManager.LayoutParams? = null
    private var menuCtx: Context? = null
    private val handler = Handler(Looper.getMainLooper())

    private val autoDismiss = Runnable { menuCtx?.let { dismiss(it) } }

    fun toast(ctx: Context, msg: String) {
        handler.post { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() }
    }

    fun haptic(ctx: Context) {
        runCatching {
            val v = (ctx.getSystemService(Context.VIBRATOR_SERVICE)
                    as? android.os.Vibrator)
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

    fun show(ctx: Context, entry: TokenEntry?, cb: Callback) {
        dismiss(ctx)

        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val density = ctx.resources.displayMetrics.density
        fun dip(v: Float): Int = (v * density).toInt()

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dip(6f), dip(6f), dip(6f), dip(6f))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dip(16f).toFloat()
                setColor(0xFF1E1838.toInt())
                setStroke(dip(1f), 0x66_8B5CF6)
            }
            elevation = dip(10f).toFloat()
        }

        // 标题行：显示当前是哪一条
        val header = TextView(ctx).apply {
            text = entry?.let { it.name.ifBlank { it.platform.label } } ?: "未解锁"
            setTextColor(0xFF8B87A8.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dip(10f), dip(8f), dip(10f), dip(6f))
        }
        card.addView(header)

        fun addItem(label: String, danger: Boolean = false, onClick: () -> Unit) {
            val tv = TextView(ctx).apply {
                text = label
                setTextColor(if (danger) 0xFFFF5F6D.toInt() else Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                setPadding(dip(10f), dip(11f), dip(14f), dip(11f))
                isClickable = true
                setOnClickListener {
                    onClick()
                    dismiss(ctx)
                }
            }
            card.addView(tv)
        }

        addItem("复制验证码") { haptic(ctx); cb.onCopy() }
        addItem("切换显示的条目") { cb.onPickEntry() }
        addItem("隐藏悬浮球", danger = true) { cb.onHide() }

        val lp = WindowManager.LayoutParams(
            dip(176f),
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
            // 稍微偏上，避免被手指挡住
            y = -dip(60f)
        }

        // 点菜单外面关闭
        card.setOnTouchListener { v, ev ->
            if (ev.actionMasked == android.view.MotionEvent.ACTION_OUTSIDE) {
                dismiss(ctx); true
            } else v.performClick(); false
        }

        runCatching { wm.addView(card, lp) }
        menuView = card
        menuParams = lp
        menuCtx = ctx

        // 4 秒自动收起，避免用户忘了关
        handler.postDelayed(autoDismiss, 4000)
    }

    fun dismiss(ctx: Context) {
        handler.removeCallbacks(autoDismiss)
        menuView?.let { v ->
            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            runCatching { wm?.removeView(v) }
        }
        menuView = null
        menuParams = null
        menuCtx = null
    }
}
