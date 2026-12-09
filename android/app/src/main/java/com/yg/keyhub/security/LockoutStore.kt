package com.yg.keyhub.security

import android.content.Context

/**
 * 失败次数的**持久化**存储。
 *
 * 与保险库数据分开存：换 PIN、清空条目都不会顺手把计数清掉。
 * 用 commit()（同步写）而不是 apply()，因为必须在「返回给用户结果之前」落盘，
 * 否则用户在写入完成的瞬间强杀进程就能绕过计数。
 */
class LockoutStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREF, Context.MODE_PRIVATE)

    private var cachedFails: Int = prefs.getInt(K_FAILS, 0)
    private var cachedLastAt: Long = prefs.getLong(K_LAST, 0L)

    /** 当前状态（会实时计算剩余等待） */
    fun state(now: Long = System.currentTimeMillis()): LockoutPolicy.State =
        LockoutPolicy.evaluate(cachedFails, cachedLastAt, now)

    /** 记一次失败，返回记完之后的状态 */
    fun recordFailure(now: Long = System.currentTimeMillis()): LockoutPolicy.State {
        cachedFails += 1
        cachedLastAt = now
        prefs.edit()
            .putInt(K_FAILS, cachedFails)
            .putLong(K_LAST, cachedLastAt)
            .commit()
        return LockoutPolicy.evaluate(cachedFails, cachedLastAt, now)
    }

    /** 解锁成功：清零 */
    fun clear() {
        cachedFails = 0
        cachedLastAt = 0L
        prefs.edit()
            .remove(K_FAILS)
            .remove(K_LAST)
            .commit()
    }

    companion object {
        private const val PREF = "tokenvault_lockout"
        private const val K_FAILS = "fails"
        private const val K_LAST = "last_fail_at"
    }
}
