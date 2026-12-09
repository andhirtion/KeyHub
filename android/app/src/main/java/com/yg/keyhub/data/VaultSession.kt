package com.yg.keyhub.data

import com.yg.keyhub.security.VaultCrypto
import javax.crypto.SecretKey

/**
 * 进程级解锁会话。
 *
 * 为什么需要它：
 * [com.yg.keyhub.VaultViewModel] 里的密钥和解锁状态是 ViewModel 私有的，
 * 但「快捷设置磁贴」是一个独立组件（TileService），它读到的是同一个进程，
 * 却拿不到 ViewModel 的实例。如果没有这层共享，磁贴就只能显示「未解锁」，
 * 而这个功能的意义恰恰是「不打开 App 也能取码」。
 *
 * 安全边界（重要）：
 *  - 这里只存**解密后的密钥对象与条目快照**，和 ViewModel 内存里的那份同级；
 *  - 生命周期严格绑定「解锁 → 锁定」：`lock()` 一调用就全部清空；
 *  - 只在内存，永不下盘；
 *  - 进程被杀，这里自然消失，与 ViewModel 的行为一致。
 *
 * 也就是说，它没有降低原有安全等级 —— 解锁期间密钥本来就必须在内存里存在。
 */
object VaultSession {

    /** 解锁密钥；null 表示当前锁定 */
    @Volatile
    var key: SecretKey? = null
        private set

    /** 条目快照；解锁时由仓库推送。磁贴读它算码 */
    @Volatile
    var entries: List<TokenEntry> = emptyList()
        private set

    /** 每次解锁 / 锁定 / 条目变更都 +1，UI 层可据此刷新 */
    @Volatile
    var revision: Long = 0L
        private set

    val isUnlocked: Boolean get() = key != null

    /** 解锁成功后调用 */
    fun unlocked(k: SecretKey, list: List<TokenEntry>) {
        key = k
        entries = list
        revision++
    }

    /** 条目增删改后同步快照（不改变解锁状态） */
    fun updateEntries(list: List<TokenEntry>) {
        if (key == null) return
        entries = list
        revision++
    }

    /** 锁定：清空一切 */
    fun lock() {
        key = null
        entries = emptyList()
        revision++
    }

    /**
     * 磁贴要显示的那一条：优先「收藏」，否则第一个 CODE 类型条目。
     * 返回 null 表示没有可显示的动态码。
     */
    fun tileEntry(): TokenEntry? {
        if (key == null) return null
        val codes = entries.filter { it.type == EntryType.CODE && it.secret.isNotBlank() }
        if (codes.isEmpty()) return null
        return codes.firstOrNull { it.favorite } ?: codes.first()
    }
}
