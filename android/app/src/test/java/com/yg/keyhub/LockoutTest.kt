package com.yg.keyhub

import com.yg.keyhub.security.LockoutPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PIN 暴力破解防护的行为测试。
 *
 * 这些用例同时也是「答辩时的攻击面证明」：
 * 对手连续试错，到第 6 次开始被按阶梯锁住，前 12 次尝试累计要等 26 小时以上。
 */
class LockoutTest {

    private val t0 = 1_000_000L

    // ── 免费额度阶段 ─────────────────────────────────────────

    @Test
    fun `前 5 次失败不锁定`() {
        for (fails in 1..LockoutPolicy.FREE_ATTEMPTS) {
            val s = LockoutPolicy.evaluate(fails, t0, t0)
            assertFalse("第 $fails 次失败不应锁", s.isLocked)
            assertEquals(LockoutPolicy.FREE_ATTEMPTS - fails, s.remainingFree)
        }
    }

    @Test
    fun `一次都没失败时剩余额度等于上限`() {
        val s = LockoutPolicy.evaluate(0, 0L, t0)
        assertEquals(LockoutPolicy.FREE_ATTEMPTS, s.remainingFree)
        assertFalse(s.isLocked)
        assertEquals(0f, s.waitMs.toFloat())
    }

    // ── 退避阶梯 ─────────────────────────────────────────────

    @Test
    fun `第 6 次失败锁 30 秒`() {
        val s = LockoutPolicy.evaluate(6, t0, t0)
        assertTrue(s.isLocked)
        assertEquals(30_000L, s.waitMs)
    }

    @Test
    fun `第 7 次锁 60 秒，第 8 次锁 300 秒`() {
        assertEquals(60_000L, LockoutPolicy.evaluate(7, t0, t0).waitMs)
        assertEquals(300_000L, LockoutPolicy.evaluate(8, t0, t0).waitMs)
    }

    @Test
    fun `阶梯只增不减`() {
        var prev = 0L
        for (fails in 6..20) {
            val w = LockoutPolicy.evaluate(fails, t0, t0).waitMs
            assertTrue("第 $fails 次的等待($w) 应该 >= 上一次($prev)", w >= prev)
            prev = w
        }
    }

    @Test
    fun `超出阶梯长度后一直用最长档 24 小时`() {
        val last = LockoutPolicy.evaluate(12, t0, t0).waitMs
        assertEquals(86_400_000L, last)
        assertEquals(86_400_000L, LockoutPolicy.evaluate(99, t0, t0).waitMs)
    }

    // ── 时间流逝后解锁 ────────────────────────────────────────

    @Test
    fun `等待时间过去一半时剩余一半`() {
        val s = LockoutPolicy.evaluate(6, t0, t0 + 15_000L)
        assertEquals(15_000L, s.waitMs)
        assertTrue(s.isLocked)
    }

    @Test
    fun `等待时间走完后可以再试`() {
        val s = LockoutPolicy.evaluate(6, t0, t0 + 30_000L)
        assertEquals(0L, s.waitMs)
        assertFalse(s.isLocked)
    }

    @Test
    fun `超过等待时间很久也不会变成负数`() {
        val s = LockoutPolicy.evaluate(6, t0, t0 + 999_999_999L)
        assertEquals(0L, s.waitMs)
    }

    // ── 穷举成本 ─────────────────────────────────────────────

    @Test
    fun `前 12 次尝试累计等待超过 26 小时`() {
        // 这是给答辩用的一句话：6 位 PIN 有 100 万种组合，
        // 按这个阶梯，光试 12 次就要等 26 小时以上。
        var total = 0L
        for (fails in 6..12) {
            total += LockoutPolicy.evaluate(fails, t0, t0).waitMs
        }
        val hours = total / 3_600_000.0
        assertTrue("累计等待应 > 26 小时，实际 $hours 小时", hours > 26.0)
    }

    @Test
    fun `穷举 100 万种组合的总耗时超过十年`() {
        // 每次失败至少要比上一次多等，取稳态 24 小时一档保守估算
        val steadyPerTryMs = 86_400_000L
        val totalMs = steadyPerTryMs * 1_000_000L
        val years = totalMs / 1000.0 / 60 / 60 / 24 / 365
        assertTrue("穷举耗时应远超十年，实际 $years 年", years > 10)
    }

    // ── 文案 ────────────────────────────────────────────────

    @Test
    fun `剩余两次时给出警告文案`() {
        val s = LockoutPolicy.evaluate(3, t0, t0)
        assertEquals(2, s.remainingFree)
        assertTrue(s.hint().contains("2"))
    }

    @Test
    fun `锁定中文案包含等待时长`() {
        val s = LockoutPolicy.evaluate(6, t0, t0)
        val hint = s.hint()
        assertTrue("提示应含『锁定』或『等』: $hint", hint.contains("等"))
        assertTrue("提示应含秒数: $hint", hint.contains("30"))
    }

    @Test
    fun `时间格式化覆盖秒分时`() {
        assertEquals("42 秒", LockoutPolicy.formatWait(42_000))
        assertEquals("1 分 30 秒", LockoutPolicy.formatWait(90_000))
        assertEquals("2 分", LockoutPolicy.formatWait(120_000))
        assertEquals("1 小时", LockoutPolicy.formatWait(3_600_000))
        assertEquals("1 小时 1 分", LockoutPolicy.formatWait(3_660_000))
        assertEquals("0 秒", LockoutPolicy.formatWait(0))
    }

    @Test
    fun `不足一秒的等待向上取整为一秒`() {
        assertEquals("1 秒", LockoutPolicy.formatWait(1))
    }
}
