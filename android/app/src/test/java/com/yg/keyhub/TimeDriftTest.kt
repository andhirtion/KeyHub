package com.yg.keyhub

import com.yg.keyhub.util.TimeDrift
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 时间漂移诊断的行为测试 */
class TimeDriftTest {

    private val t0 = 1_800_000_000_000L

    @Test
    fun `完全一致时判定 OK`() {
        val r = TimeDrift.evaluate(t0, t0)
        assertEquals(TimeDrift.Verdict.OK, r.verdict)
        assertEquals(0L, r.driftMs)
        assertEquals("无偏差", r.humanDrift)
    }

    @Test
    fun `4 秒偏差仍在容差内`() {
        val r = TimeDrift.evaluate(t0 + 4_000, t0)
        assertEquals(TimeDrift.Verdict.OK, r.verdict)
    }

    @Test
    fun `5 秒偏差开始警告`() {
        val r = TimeDrift.evaluate(t0 + 5_000, t0)
        assertEquals(TimeDrift.Verdict.WARN, r.verdict)
        assertTrue(r.hint.contains("自动设置时间"))
    }

    @Test
    fun `29 秒偏差仍是警告`() {
        assertEquals(TimeDrift.Verdict.WARN, TimeDrift.evaluate(t0 + 29_000, t0).verdict)
    }

    @Test
    fun `30 秒偏差判定为不可用`() {
        val r = TimeDrift.evaluate(t0 + 30_000, t0)
        assertEquals(TimeDrift.Verdict.BAD, r.verdict)
        assertTrue("应提示一定会失败", r.hint.contains("一定"))
    }

    @Test
    fun `手机慢了要说明慢`() {
        // 服务端时间更晚 => 手机慢了
        val r = TimeDrift.evaluate(t0 + 47_000, t0)
        assertTrue("应说明慢了: ${r.humanDrift}", r.humanDrift.contains("慢"))
        assertTrue(r.humanDrift.contains("47"))
    }

    @Test
    fun `手机快了要说明快`() {
        val r = TimeDrift.evaluate(t0 - 47_000, t0)
        assertTrue("应说明快了: ${r.humanDrift}", r.humanDrift.contains("快"))
        assertTrue(r.humanDrift.contains("47"))
    }

    @Test
    fun `分钟级偏差格式化正确`() {
        val r = TimeDrift.evaluate(t0 + 72_000, t0)
        assertTrue("应含分钟: ${r.humanDrift}", r.humanDrift.contains("分"))
    }

    @Test
    fun `小时级偏差格式化正确`() {
        val r = TimeDrift.evaluate(t0 + 3_660_000, t0)
        assertTrue("应含小时: ${r.humanDrift}", r.humanDrift.contains("小时"))
    }

    // ── HTTP Date 解析 ──────────────────────────────────────

    @Test
    fun `解析标准 RFC1123 日期`() {
        val ms = TimeDrift.parseHttpDate("Tue, 09 Dec 2026 10:30:00 GMT")
        assertNotNull(ms)
        // 用 Calendar 反算，避免手写时间戳出错
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("GMT")).apply {
            clear()
            set(2026, java.util.Calendar.DECEMBER, 9, 10, 30, 0)
        }
        assertEquals(cal.timeInMillis, ms!!)
    }

    @Test
    fun `解析带其它时区的日期`() {
        val gmt = TimeDrift.parseHttpDate("Tue, 09 Dec 2026 10:30:00 GMT")!!
        val same = TimeDrift.parseHttpDate("Tue, 09 Dec 2026 10:30:00 UTC")!!
        // UTC 与 GMT 是同一时刻
        assertEquals(gmt, same)
    }

    @Test
    fun `空头返回 null`() {
        assertNull(TimeDrift.parseHttpDate(null))
        assertNull(TimeDrift.parseHttpDate(""))
        assertNull(TimeDrift.parseHttpDate("   "))
    }

    @Test
    fun `垃圾字符串返回 null`() {
        assertNull(TimeDrift.parseHttpDate("not a date"))
        assertNull(TimeDrift.parseHttpDate("2026-12-09"))  // 非 HTTP 标准格式
    }

    @Test
    fun `端到端 从 Date 头算出偏差`() {
        // 服务端说 10:30:00，本机认为 10:29:13 => 手机慢了 47 秒
        val server = TimeDrift.parseHttpDate("Tue, 09 Dec 2026 10:30:00 GMT")!!
        val local = server - 47_000
        val r = TimeDrift.evaluate(server, local)
        assertEquals(TimeDrift.Verdict.BAD, r.verdict)
        assertEquals(47_000L, r.driftMs)
        assertTrue(r.humanDrift.contains("慢"))
    }
}
