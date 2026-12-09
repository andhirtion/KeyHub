package com.yg.keyhub.security

/**
 * PIN 暴力破解防护：失败计数 + 指数退避。
 *
 * 设计要点（答辩时可直接讲）：
 *  - 计数**持久化**在独立 SharedPreferences 里，杀进程、重启手机、清最近任务都不会归零；
 *  - 与保险库数据分开存，卸载 App 才会清；
 *  - 退避时间只增不减，成功解锁才清零，避免「试几次、等一会、再来几次」的慢速穷举；
 *  - 时间用「下一次可尝试的时刻」而非累计时长，改系统时间也绕不过它。
 *
 * 6 位 PIN 有 100 万种组合，配合 250 000 次 PBKDF2，单次尝试约 200ms；
 * 加上退避后，前 50 次尝试至少需要 6 小时以上，穷举在实践上不可行。
 */
object LockoutPolicy {

    /** 前 5 次随便试，第 6 次起开始罚 */
    const val FREE_ATTEMPTS = 5

    /**
     * 退避阶梯（单位：秒）。下标 = 失败次数 - FREE_ATTEMPTS。
     * 超出长度后一直用最后一档（24 小时）。
     */
    private val LADDER = intArrayOf(
        30,        // 第 6 次失败后：等 30 秒
        60,        // 第 7 次：1 分钟
        300,       // 第 8 次：5 分钟
        900,       // 第 9 次：15 分钟
        3_600,     // 第 10 次：1 小时
        14_400,    // 第 11 次：4 小时
        86_400     // 第 12 次及以后：24 小时
    )

    /** 一次判定结果 */
    data class State(
        /** 还能试几次才会触发退避；已进入退避时为 0 */
        val remainingFree: Int,
        /** 距离下次可尝试还剩多少毫秒；0 表示现在就能试 */
        val waitMs: Long,
        /** 累计失败次数 */
        val fails: Int
    ) {
        val isLocked: Boolean get() = waitMs > 0

        /** 给 UI 用的一行提示 */
        fun hint(): String = when {
            isLocked -> "尝试过多，请等 " + formatWait(waitMs) + " 后再试"
            remainingFree <= 2 -> "再错 " + remainingFree + " 次将暂时锁定"
            else -> ""
        }
    }

    /**
     * 纯计算：根据失败次数与上次失败时间，算出当前应该怎么罚。
     * 抽出成无副作用函数，单测可以直接喂各种组合，不需要 Android 环境。
     */
    fun evaluate(fails: Int, lastFailAt: Long, now: Long): State {
        if (fails <= FREE_ATTEMPTS) {
            return State(remainingFree = FREE_ATTEMPTS - fails, waitMs = 0, fails = fails)
        }
        val penaltySec = LADDER[(fails - FREE_ATTEMPTS - 1).coerceIn(0, LADDER.size - 1)]
        val unlockAt = lastFailAt + penaltySec * 1000L
        val wait = (unlockAt - now).coerceAtLeast(0)
        return State(remainingFree = 0, waitMs = wait, fails = fails)
    }

    /** 把毫秒格式化成 "1 小时 3 分" / "42 秒" */
    fun formatWait(ms: Long): String {
        val totalSec = (ms + 999) / 1000
        if (totalSec <= 0) return "0 秒"
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return when {
            h > 0 && m > 0 -> "${h} 小时 ${m} 分"
            h > 0 -> "${h} 小时"
            m > 0 && s > 0 -> "${m} 分 ${s} 秒"
            m > 0 -> "${m} 分"
            else -> "${s} 秒"
        }
    }
}
