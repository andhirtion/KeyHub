package com.yg.keyhub.util

/**
 * 关键词高亮：把搜索命中的片段标出来。
 *
 * 列表搜索如果只是「过滤出结果」但不标出命中位置，用户会困惑
 * 「这条为什么被搜出来」—— 尤其是命中在备注里、屏幕上根本看不到的时候。
 *
 * 实现上返回下标区间而不是直接拼 AnnotatedString，
 * 这样调用方可以决定用哪种高亮样式（背景块 / 变色 / 下划线），
 * 也方便单元测试。
 */
object SearchHighlight {

    /**
     * 找出 [text] 里所有 [query] 出现的位置（不区分大小写）。
     *
     * 返回的是**闭区间** `start..endInclusive`（Kotlin 的 IntRange 语义是闭的），
     * 例如 "GitHub" 匹配 "git" 返回 `0..2`，对应下标 0、1、2 三个字符。
     * 便于直接喂给 `AnnotatedString.addStyle`（它要的就是闭区间）。
     */
    fun ranges(text: String, query: String): List<IntRange> {
        val q = query.trim()
        if (q.isEmpty() || text.isEmpty()) return emptyList()

        val lowerText = text.lowercase()
        val lowerQuery = q.lowercase()

        val out = ArrayList<IntRange>()
        var from = 0
        while (true) {
            val i = lowerText.indexOf(lowerQuery, from)
            if (i < 0) break
            out.add(i until (i + q.length))   // until 产生的是闭区间语义的 IntRange
            from = i + q.length
            if (from >= text.length) break
        }
        return out
    }

    /** 文本里是否命中（列表过滤时用，等价于 ranges 非空但更省） */
    fun matches(text: String, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return text.contains(q, ignoreCase = true)
    }

    /**
     * 摘要：命中在长文本末尾时，截取命中附近的一段，
     * 避免「标题里没命中、备注里命中」时用户看不到原因。
     */
    fun snippet(text: String, query: String, radius: Int = 14): String {
        val q = query.trim()
        if (q.isEmpty() || text.isEmpty()) return text
        val idx = text.indexOf(q, ignoreCase = true)
        if (idx < 0) return text

        val start = (idx - radius).coerceAtLeast(0)
        val end = (idx + q.length + radius).coerceAtMost(text.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < text.length) "…" else ""
        return prefix + text.substring(start, end) + suffix
    }
}
