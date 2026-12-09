package com.yg.keyhub

import com.yg.keyhub.util.SearchHighlight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 搜索高亮与摘要的行为测试 */
class SearchHighlightTest {

    @Test
    fun `命中单个片段`() {
        val r = SearchHighlight.ranges("GitHub 主账号", "git")
        assertEquals(1, r.size)
        assertEquals(0, r[0].first)
        // ranges 返回的是闭开区间 [0,3)，即覆盖 index 0,1,2
        assertEquals(2, r[0].last)
        assertEquals(3, r[0].last + 1)
    }

    @Test
    fun `大小写不敏感`() {
        assertEquals(1, SearchHighlight.ranges("GitHub", "GITHUB").size)
        assertEquals(1, SearchHighlight.ranges("github", "GitHub").size)
    }

    @Test
    fun `命中多处`() {
        val r = SearchHighlight.ranges("abc-abc-abc", "abc")
        assertEquals(3, r.size)
        assertEquals(0, r[0].first)
        assertEquals(4, r[1].first)
        assertEquals(8, r[2].first)
    }

    @Test
    fun `空查询返回空`() {
        assertTrue(SearchHighlight.ranges("abc", "").isEmpty())
        assertTrue(SearchHighlight.ranges("abc", "   ").isEmpty())
    }

    @Test
    fun `空文本返回空`() {
        assertTrue(SearchHighlight.ranges("", "a").isEmpty())
    }

    @Test
    fun `无命中返回空`() {
        assertTrue(SearchHighlight.ranges("GitHub", "zzz").isEmpty())
    }

    @Test
    fun `区间互不重叠且升序`() {
        val r = SearchHighlight.ranges("aaaa", "aa")
        assertEquals(2, r.size)
        // 第一个 [0,2) 第二个 [2,4)
        assertEquals(0, r[0].first)
        assertEquals(2, r[1].first)
        assertTrue("第二个起点应 >= 第一个终点", r[1].first >= r[0].last + 1)
    }

    @Test
    fun `matches 判定`() {
        assertTrue(SearchHighlight.matches("GitHub", "hub"))
        assertTrue(SearchHighlight.matches("GitHub", ""))
        assertFalse(SearchHighlight.matches("GitHub", "zzz"))
    }

    @Test
    fun `摘要会截取命中附近`() {
        val text = "这是一段很长的备注文字，中间藏着 GitHub 这个关键词，后面还有很多内容"
        val s = SearchHighlight.snippet(text, "GitHub", radius = 6)
        assertTrue("应包含命中词", s.contains("GitHub"))
        assertTrue("应比原文短", s.length < text.length)
        assertTrue("左侧被截断应有省略号", s.startsWith("…"))
        assertTrue("右侧被截断应有省略号", s.endsWith("…"))
    }

    @Test
    fun `摘要命中在开头时不加左侧省略号`() {
        val s = SearchHighlight.snippet("GitHub 在最前面，后面一长串内容用来测试截断", "GitHub", radius = 4)
        assertFalse(s.startsWith("…"))
        assertTrue(s.contains("GitHub"))
    }

    @Test
    fun `摘要无命中时原样返回`() {
        val text = "完全没有关键词的一段话"
        assertEquals(text, SearchHighlight.snippet(text, "zzz"))
    }

    @Test
    fun `摘要短文本不截断`() {
        assertEquals("GitHub", SearchHighlight.snippet("GitHub", "Git", radius = 20))
    }
}
