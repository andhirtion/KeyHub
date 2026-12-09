package com.yg.keyhub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 悬浮球 / 通知栏的**换码跟随**算法测试。
 *
 * 之前的 bug：悬浮球只在显示时刷新一次，之后再也不变，
 * 用户看到的是过期的码，复制出去会登录失败。
 *
 * 修法不是「每 500ms 轮询」（耗电），而是算出距离下一个周期边界的毫秒数，
 * 到点精确刷新。这里验证这个计算在各种时间点上都是对的。
 */
class RefreshTimingTest {

    /**
     * 与 FloatingCodeWindow.scheduleNextRefresh 等价的纯函数：
     * 给定当前时刻与周期，还要等多久才到下一个边界。
     */
    private fun waitToNextBoundary(nowMs: Long, periodMs: Long): Long {
        // 多等 80ms，确保跨过边界后取到的是新码
        return periodMs - (nowMs % periodMs) + 80L
    }

    @Test
    fun `周期起始刻立刻就要等满一个周期`() {
        val w = waitToNextBoundary(0L, 30_000L)
        assertEquals(30_080L, w)
    }

    @Test
    fun `周期过半时还剩一半`() {
        val w = waitToNextBoundary(15_000L, 30_000L)
        assertEquals(15_080L, w)
    }

    @Test
    fun `临近边界时只等一点点`() {
        val w = waitToNextBoundary(29_900L, 30_000L)
        assertEquals(180L, w)
    }

    @Test
    fun `刚好在边界上等于等满一轮`() {
        // 30_000 是边界，取模为 0，所以要等下一轮
        val w = waitToNextBoundary(30_000L, 30_000L)
        assertEquals(30_080L, w)
    }

    @Test
    fun `等待时间永远不超过一个周期加偏移`() {
        val period = 30_000L
        for (offset in 0 until 60) {
            val now = 1_800_000_000_000L + offset * 500L
            val w = waitToNextBoundary(now, period)
            assertTrue("等待应在 (80, 30080] 区间，实际 $w", w > 80 && w <= period + 80)
        }
    }

    @Test
    fun `等待时间始终为正，不会立即重复触发`() {
        val period = 30_000L
        for (t in 0 until 100) {
            val now = t * 297L
            assertTrue("必须是正数，否则会忙循环", waitToNextBoundary(now, period) > 0)
        }
    }

    @Test
    fun `支持 15 秒周期`() {
        val w = waitToNextBoundary(5_000L, 15_000L)
        assertEquals(10_080L, w)
    }

    @Test
    fun `支持 60 秒周期`() {
        val w = waitToNextBoundary(20_000L, 60_000L)
        assertEquals(40_080L, w)
    }

    @Test
    fun `多次刷新后与真实边界对齐`() {
        // 模拟连续刷新：每次从「上一次的边界时间」推进，应该始终落在边界上
        val period = 30_000L
        var boundary = 1_800_000_000_000L - (1_800_000_000_000L % period)
        for (i in 1..10) {
            boundary += period
            // 在边界前 80ms 触发刷新（模拟上一次 delay 的 80ms 余量造成的位置）
            val trigger = boundary - 80L
            val w = waitToNextBoundary(trigger, period)
            // trigger 距边界还有 80ms，函数再加 80ms 余量 => 160ms
            assertEquals("第 $i 次：从 boundary-80 起算应等 160ms", 160L, w)
        }
    }
}
