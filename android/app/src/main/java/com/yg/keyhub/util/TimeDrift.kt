package com.yg.keyhub.util

/**
 * 时间漂移诊断。
 *
 * TOTP 失败最常见的原因不是密钥错，而是**手机系统时间不准**：
 * 服务端按自己的时钟算码，你按手机时钟算码，差超过一个周期（30 秒）就一定对不上。
 *
 * 做法：从任何一个 HTTP 响应的 `Date` 头读服务端时间，
 * 和本机时钟比较，得出偏差。这个接口只发一个 HEAD 请求，
 * 不传任何密钥、不传任何用户信息。
 *
 * 判定阈值：
 *  - |偏差| < 5 秒   → 正常（网络往返本身就有秒级误差）
 *  - 5–30 秒         → 建议校准，有些严格的服务端已经开始拒
 *  - > 30 秒         → 一定会失败，必须校准
 */
object TimeDrift {

    enum class Verdict { OK, WARN, BAD, UNKNOWN }

    data class Result(
        /** 服务端时间 - 本机时间，正数表示手机慢了 */
        val driftMs: Long,
        val verdict: Verdict,
        val hint: String
    ) {
        /** 人类可读的偏差，例如 "慢了 47 秒" / "快了 1 分 12 秒" */
        val humanDrift: String get() {
            if (driftMs == 0L) return "无偏差"
            val abs = kotlin.math.abs(driftMs)
            val sec = abs / 1000
            val text = when {
                sec >= 3600 -> "${sec / 3600} 小时 ${(sec % 3600) / 60} 分"
                sec >= 60 -> "${sec / 60} 分 ${sec % 60} 秒"
                else -> "$sec 秒"
            }
            return if (driftMs > 0) "手机慢了 $text" else "手机快了 $text"
        }
    }

    /**
     * 纯计算：给定服务端时间与本机时间，得出结论。
     * 抽成无副作用函数，单测可以直接喂各种偏差，不需要真发网络请求。
     */
    fun evaluate(serverMs: Long, localMs: Long): Result {
        val drift = serverMs - localMs
        val abs = kotlin.math.abs(drift)

        return when {
            abs < 5_000L -> Result(
                drift, Verdict.OK,
                "时间准确，验证码不会因时钟出错"
            )
            abs < 30_000L -> Result(
                drift, Verdict.WARN,
                "时钟有偏差，建议在系统设置里打开「自动设置时间」"
            )
            else -> Result(
                drift, Verdict.BAD,
                "偏差超过 30 秒，验证码一定对不上。请立即校准系统时间"
            )
        }
    }

    /**
     * 解析 HTTP `Date` 头。
     * 标准格式是 RFC 1123：`Tue, 09 Dec 2026 10:30:00 GMT`
     * 返回 null 表示解析失败（服务端没给或格式不标准）。
     */
    fun parseHttpDate(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",   // RFC 1123（最常见）
            "EEEE, dd-MMM-yy HH:mm:ss zzz",    // RFC 850
            "EEE MMM d HH:mm:ss yyyy"          // asctime
        )
        for (p in patterns) {
            val r = runCatching {
                java.text.SimpleDateFormat(p, java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("GMT")
                }.parse(header)
            }.getOrNull()
            if (r != null) return r.time
        }
        return null
    }
}
