package com.yg.keyhub

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yg.keyhub.data.DavBackup
import com.yg.keyhub.data.DavCfg
import com.yg.keyhub.data.DavStore
import com.yg.keyhub.data.EntryType
import com.yg.keyhub.data.OtpImporter
import com.yg.keyhub.data.Platforms
import com.yg.keyhub.data.TokenEntry
import com.yg.keyhub.data.Totp
import com.yg.keyhub.data.VaultRepository
import com.yg.keyhub.data.VaultSession
import com.yg.keyhub.data.WebDavClient
import com.yg.keyhub.security.LockoutPolicy
import com.yg.keyhub.security.LockoutStore
import com.yg.keyhub.ui.theme.ThemeMode
import com.yg.keyhub.util.IconStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 全部界面状态的唯一来源。
 *
 * 密钥留在 [VaultRepository] 里，ViewModel 只负责状态流转与设置项。
 */
class VaultViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = VaultRepository(app)
    private val settings = app.getSharedPreferences("tokenvault_settings", Context.MODE_PRIVATE)
    /** PIN 失败退避：持久化计数，杀进程不清零 */
    private val lockout = LockoutStore(app)

    enum class Tab { HOME, VAULT, TOOLS, SETTINGS }

    data class State(
        val hasVault: Boolean = false,
        val unlocked: Boolean = false,
        val entries: List<TokenEntry> = emptyList(),
        val query: String = "",
        val filter: String? = null,
        val tab: Tab = Tab.HOME,
        val themeMode: ThemeMode = ThemeMode.SYSTEM,
        val hideCode: Boolean = false,
        val showRing: Boolean = true,
        val autoLockMin: Int = 3,
        val clipClearSec: Int = 30,
        val busy: Boolean = false,
        /** 是否设置了自定义背景 */
        val hasBg: Boolean = false,
        /** 背景变更计数：变化时主题层重新加载背景图 */
        val bgTick: Int = 0
    ) {
        val filtered: List<TokenEntry>
            get() {
                var list = entries
                filter?.let { f ->
                    list = when (f) {
                        FILTER_FAV -> list.filter { it.favorite }
                        FILTER_LOGIN -> list.filter { it.type == EntryType.LOGIN }
                        FILTER_CODE -> list.filter { it.type == EntryType.CODE }
                        FILTER_NOTE -> list.filter { it.type == EntryType.NOTE }
                        else -> list.filter { it.platformKey == f }
                    }
                }
                val q = query.trim()
                if (q.isNotEmpty()) {
                    list = list.filter {
                        it.name.contains(q, true) ||
                            it.account.contains(q, true) ||
                            it.platform.label.contains(q, true) ||
                            it.note.contains(q, true)
                    }
                }
                return list
            }

        /** 出现过令牌的平台，用于顶部筛选 chips */
        val usedPlatforms: List<String>
            get() = entries.map { it.platformKey }.distinct()
    }

    private val _state = MutableStateFlow(
        State(
            hasVault = repo.hasVault(),
            themeMode = loadTheme(),
            hideCode = settings.getBoolean(K_HIDE, false),
            showRing = settings.getBoolean(K_RING, true),
            autoLockMin = settings.getInt(K_AUTOLOCK, 3),
            clipClearSec = settings.getInt(K_CLIP, 30),
            hasBg = IconStore.hasBackground(app)
        )
    )
    val state: StateFlow<State> = _state.asStateFlow()

    /** 单独抽出来，避免每秒刷新整棵状态树 */
    private val _now = MutableStateFlow(System.currentTimeMillis())
    val now: StateFlow<Long> = _now.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var ticker: Job? = null

    /**
     * 仅在已解锁会话内保留 PIN 明文，用于把 PIN 封进生物识别安全区。
     * 锁屏即清空，不落盘、不进状态树。
     */
    private var sessionPin: String? = null

    fun currentPin(): String? = sessionPin

    // ── 解锁流程 ──────────────────────────────────────────────

    fun createVault(pin: String): Boolean {
        val ok = repo.create(pin.toCharArray())
        if (ok) {
            sessionPin = pin
            _state.value = _state.value.copy(hasVault = true, unlocked = true, entries = emptyList())
            repo.currentKey()?.let { VaultSession.unlocked(it, emptyList()) }
            startTicker()
            toast("保险箱已创建")
        } else {
            toast("创建失败，PIN 至少 4 位")
        }
        return ok
    }

    /** 当前锁定状态，锁屏界面每秒读一次刷新倒计时 */
    fun lockoutState(): LockoutPolicy.State = lockout.state()

    /**
     * 解锁。带失败退避：
     *  - 处于锁定窗口内直接拒绝，连 PBKDF2 都不跑（也省电、防时序探测）；
     *  - 密码错一次记一次，持久化落盘；
     *  - 成功立刻清零。
     */
    fun unlock(pin: String): Boolean {
        val now = System.currentTimeMillis()

        // 1) 还在惩罚窗口里：拒绝，并且不泄露「密码对不对」
        val before = lockout.state(now)
        if (before.isLocked) {
            toast(before.hint())
            return false
        }

        // 2) 真的去试
        val ok = repo.unlock(pin.toCharArray())
        if (ok) {
            lockout.clear()
            sessionPin = pin
            val list = repo.all()
            _state.value = _state.value.copy(
                hasVault = true,
                unlocked = true,
                entries = list
            )
            // 同步给进程级会话，供快捷设置磁贴读取
            repo.currentKey()?.let { VaultSession.unlocked(it, list) }
            startTicker()
        } else {
            val after = lockout.recordFailure(now)
            toast(
                if (after.isLocked) after.hint()
                else when (after.remainingFree) {
                    in 1..2 -> after.hint()
                    else -> "PIN 不正确，还可以再试 " + after.remainingFree + " 次"
                }
            )
        }
        return ok
    }

    fun lock() {
        repo.lock()
        VaultSession.lock()
        sessionPin = null
        ticker?.cancel()
        ticker = null
        _state.value = _state.value.copy(unlocked = false, entries = emptyList(), query = "", filter = null, tab = Tab.HOME)
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = viewModelScope.launch {
            while (isActive) {
                _now.value = System.currentTimeMillis()
                delay(500)
            }
        }
    }

    // ── 增删改 ───────────────────────────────────────────────

    fun saveEntry(entry: TokenEntry) {
        repo.upsert(entry)
        refresh()
        toast("已保存")
        autoDavBackup()
    }

    fun deleteEntry(id: String) {
        repo.delete(id)
        refresh()
        toast("已删除")
        autoDavBackup()
    }

    fun toggleFavorite(id: String) {
        repo.toggleFavorite(id)
        refresh()
    }

    fun byId(id: String): TokenEntry? = repo.byId(id)

    private fun refresh() {
        val list = repo.all()
        _state.value = _state.value.copy(entries = list)
        // 条目变了，磁贴那份快照也要跟着变，否则磁贴会显示旧码
        VaultSession.updateEntries(list)
    }

    // ── 搜索 / 筛选 / Tab ────────────────────────────────────

    fun setQuery(q: String) {
        _state.value = _state.value.copy(query = q)
    }

    fun setFilter(key: String?) {
        _state.value = _state.value.copy(filter = key)
    }

    fun setTab(tab: Tab) {
        _state.value = _state.value.copy(tab = tab)
    }

    // ── 设置项 ───────────────────────────────────────────────

    fun setTheme(mode: ThemeMode) {
        settings.edit().putString(K_THEME, mode.name).apply()
        _state.value = _state.value.copy(themeMode = mode)
    }

    fun setHideCode(v: Boolean) {
        settings.edit().putBoolean(K_HIDE, v).apply()
        _state.value = _state.value.copy(hideCode = v)
    }

    fun setShowRing(v: Boolean) {
        settings.edit().putBoolean(K_RING, v).apply()
        _state.value = _state.value.copy(showRing = v)
    }

    fun setAutoLock(min: Int) {
        settings.edit().putInt(K_AUTOLOCK, min).apply()
        _state.value = _state.value.copy(autoLockMin = min)
    }

    fun setClipClear(sec: Int) {
        settings.edit().putInt(K_CLIP, sec).apply()
        _state.value = _state.value.copy(clipClearSec = sec)
    }

    fun changePin(old: String, new: String): Boolean {
        val ok = repo.changePin(old.toCharArray(), new.toCharArray())
        if (ok) sessionPin = new
        toast(if (ok) "PIN 已更新" else "原 PIN 不正确")
        return ok
    }

    // ── 自定义背景 ───────────────────────────────────────────

    fun setBackground(uri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                IconStore.saveBackground(getApplication(), uri)
            }
            if (ok) {
                _state.value = _state.value.copy(
                    hasBg = true,
                    bgTick = _state.value.bgTick + 1
                )
                toast("背景已更新")
            } else {
                toast("这张图片读不出来，换一张")
            }
        }
    }

    fun clearBackground() {
        IconStore.clearBackground(getApplication())
        _state.value = _state.value.copy(hasBg = false, bgTick = _state.value.bgTick + 1)
        toast("已恢复默认背景")
    }

    // ── WebDAV 云备份 ────────────────────────────────────────

    fun davCfg(): DavCfg = DavStore.load(getApplication())

    fun davSave(cfg: DavCfg) = DavStore.save(getApplication(), cfg)

    /** 测连通：[done] 在主线程回调 (成功?, 文案) */
    fun davTest(cfg: DavCfg, done: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val (ok, msg) = when (val out = withContext(Dispatchers.IO) { WebDavClient.test(cfg) }) {
                is WebDavClient.Out.Ok -> true to out.text
                is WebDavClient.Out.Err -> false to out.msg
            }
            done(ok, msg)
        }
    }

    /** 立即备份到云端。[pin] 为空则用当前解锁用的 PIN 作备份密码 */
    fun davUpload(cfg: DavCfg, pin: String?, done: (Boolean, String) -> Unit) {
        val usePin = pin?.takeIf { it.length >= 4 } ?: currentPin() ?: ""
        if (usePin.length < 4) {
            done(false, "备份密码至少 4 位（留空则用解锁 PIN）")
            return
        }
        viewModelScope.launch {
            val json = repo.exportEncrypted(usePin.toCharArray())
            if (json == null) {
                done(false, "生成备份内容失败")
                return@launch
            }
            val out = withContext(Dispatchers.IO) { WebDavClient.upload(cfg, json) }
            val msg = when (out) {
                is WebDavClient.Out.Ok -> out.text
                is WebDavClient.Out.Err -> out.msg
            }
            if (out is WebDavClient.Out.Ok) {
                val now = System.currentTimeMillis()
                DavStore.mark(getApplication(), now, msg)
                DavStore.addHistory(getApplication(), DavBackup(out.savedAs, now, json.length.toLong(), out.savedAs == "backup.json"))
            }
            done(out is WebDavClient.Out.Ok, msg)
        }
    }

    /** 本地记账的历史（不联网，主线程安全） */
    fun davLocalHistory(): List<DavBackup> = DavStore.history(getApplication())

    /**
     * 列云端可恢复的备份。
     *
     * **只返回云端真实存在的文件**：查不到就是空表，绝不拿本机记账去凑数。
     */
    fun davList(cfg: DavCfg, done: (List<DavBackup>) -> Unit) {
        viewModelScope.launch {
            val remote = try {
                withContext(Dispatchers.IO) {
                    if (cfg.configured) WebDavClient.list(cfg) else emptyList()
                }
            } catch (e: Exception) {
                emptyList()
            }
            done(remote)
        }
    }

    /** 从云端恢复指定那一次（[name] 为文件名） */
    fun davRestoreNamed(cfg: DavCfg, name: String, pin: String?, done: (Boolean, String) -> Unit) {
        val usePin = pin?.takeIf { it.length >= 4 } ?: currentPin() ?: ""
        if (usePin.length < 4) {
            done(false, "备份密码至少 4 位（留空则用解锁 PIN）")
            return
        }
        viewModelScope.launch {
            val out = withContext(Dispatchers.IO) { WebDavClient.restoreNamed(cfg, name) }
            if (out is WebDavClient.Out.Err) {
                done(false, out.msg)
                return@launch
            }
            val text = (out as WebDavClient.Out.Ok).text
            val env = repo.importEnvelope(text, usePin.toCharArray())
            if (env == null) {
                done(false, "密码不对或那份备份已损坏")
                return@launch
            }
            val n = repo.replaceAll(env.first)
            applySettings(env.second)
            refresh()
            done(true, "已用 $name 覆盖：$n 条" + if (env.second.isNotEmpty()) " · 设置已还原" else "")
        }
    }

    /** 从云端恢复：整份覆盖本地库与设置 */
    fun davRestore(cfg: DavCfg, pin: String?, done: (Boolean, String) -> Unit) {
        val usePin = pin?.takeIf { it.length >= 4 } ?: currentPin() ?: ""
        if (usePin.length < 4) {
            done(false, "备份密码至少 4 位（留空则用解锁 PIN）")
            return
        }
        viewModelScope.launch {
            val out = withContext(Dispatchers.IO) { WebDavClient.download(cfg) }
            if (out is WebDavClient.Out.Err) {
                done(false, out.msg)
                return@launch
            }
            val text = (out as WebDavClient.Out.Ok).text
            val env = repo.importEnvelope(text, usePin.toCharArray())
            if (env == null) {
                done(false, "密码不对或云端文件已损坏")
                return@launch
            }
            val n = repo.replaceAll(env.first)
            applySettings(env.second)
            refresh()
            done(true, "已从云端覆盖：$n 条" + if (env.second.isNotEmpty()) " · 设置已还原" else "")
        }
    }

    /** 备份里带回来的设置：写回 prefs 并同步界面状态 */
    private fun applySettings(s: Map<String, String>) {
        if (s.isEmpty()) return
        val e = settings.edit()
        s[K_THEME]?.let { e.putString(K_THEME, it) }
        s[K_HIDE]?.let { e.putBoolean(K_HIDE, it == "true") }
        s[K_RING]?.let { e.putBoolean(K_RING, it == "true") }
        s[K_AUTOLOCK]?.let { e.putInt(K_AUTOLOCK, it.toIntOrNull() ?: 3) }
        s[K_CLIP]?.let { e.putInt(K_CLIP, it.toIntOrNull() ?: 30) }
        e.apply()
        _state.update {
            it.copy(
                themeMode = loadTheme(),
                hideCode = settings.getBoolean(K_HIDE, false),
                showRing = settings.getBoolean(K_RING, true),
                autoLockMin = settings.getInt(K_AUTOLOCK, 3),
                clipClearSec = settings.getInt(K_CLIP, 30)
            )
        }
    }

    /** 导出时带上的设置快照 */
    private fun settingsSnapshot(): Map<String, String> = mapOf(
        K_THEME to loadTheme().name,
        K_HIDE to settings.getBoolean(K_HIDE, false).toString(),
        K_RING to settings.getBoolean(K_RING, true).toString(),
        K_AUTOLOCK to settings.getInt(K_AUTOLOCK, 3).toString(),
        K_CLIP to settings.getInt(K_CLIP, 30).toString()
    )

    /** 自动备份：改动后等 8 秒再传，连续编辑只上传最后一份 */
    private var davJob: Job? = null

    private fun autoDavBackup() {
        val cfg = DavStore.load(getApplication())
        if (!cfg.configured || !cfg.auto) return
        val pin = currentPin() ?: return
        davJob?.cancel()
        davJob = viewModelScope.launch {
            delay(8000)
            if (!isActive) return@launch
            val json = repo.exportEncrypted(pin.toCharArray()) ?: return@launch
            val out = withContext(Dispatchers.IO) { WebDavClient.upload(cfg, json) }
            val msg = when (out) {
                is WebDavClient.Out.Ok -> out.text
                is WebDavClient.Out.Err -> out.msg
            }
            val now = System.currentTimeMillis()
            DavStore.mark(getApplication(), now, msg)
            if (out is WebDavClient.Out.Ok) {
                DavStore.addHistory(getApplication(), DavBackup(out.savedAs, now, json.length.toLong(), out.savedAs == "backup.json"))
            }
        }
    }

    // ── 导入 / 导出 ──────────────────────────────────────────

    /**
     * 导出全部令牌为标准 otpauth 文本（每行一条）。
     *
     * 与「导出加密备份」的区别：
     *  - 加密备份是**整库快照**，只能被钥枢自己读回，适合换机还原；
     *  - 这个导出是**通用格式**，Aegis / andOTP / 2FAS / Bitwarden 都能吃，
     *    适合「我要换用别的认证器」。
     *
     * 代价是明文：otpauth 链接里密钥是可见的。
     * 所以调用方必须让用户明确知道这一点（设置页文案已写明）。
     */
    fun exportPlain(): String {
        val codes = repo.all().filter {
            it.type == EntryType.CODE && it.secret.isNotBlank()
        }
        if (codes.isEmpty()) {
            toast("没有可导出的动态码")
            return ""
        }
        val text = com.yg.keyhub.util.OtpExporter.toOtpAuthList(codes)
        toast("已导出 ${codes.size} 条令牌")
        return text
    }

    /**
     * 校验系统时间偏差。
     *
     * 发一个 HEAD 请求到 GitHub（能用且响应快），
     * 只读 `Date` 响应头 —— 不传任何密钥，也没有任何请求体。
     */
    fun checkTimeDrift(onResult: (String) -> Unit) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val result = runCatching {
                val conn = (java.net.URL("https://api.github.com/").openConnection()
                        as java.net.HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", "KeyHub-TimeCheck")
                }
                try {
                    conn.connect()
                    val dateHeader = conn.getHeaderField("Date")
                    val serverMs = com.yg.keyhub.util.TimeDrift.parseHttpDate(dateHeader)
                    val localMs = System.currentTimeMillis()
                    conn.disconnect()
                    if (serverMs == null) null
                    else com.yg.keyhub.util.TimeDrift.evaluate(serverMs, localMs)
                } finally {
                    runCatching { conn.disconnect() }
                }
            }.getOrNull()

            val msg = when {
                result == null -> "连不上服务器，无法校验（不影响离线出码）"
                result.verdict == com.yg.keyhub.util.TimeDrift.Verdict.OK ->
                    "✓ ${result.humanDrift}，时间准确"
                else -> "${result.humanDrift} · ${result.hint}"
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                onResult(msg)
            }
        }
    }

    fun exportBackup(pin: String): String? {
        val text = repo.exportEncrypted(pin.toCharArray(), settingsSnapshot())
        if (text == null) toast("导出失败")
        return text
    }

    /** 从文件导入：整份覆盖条目与设置 */
    fun importBackup(text: String, pin: String) {
        val env = repo.importEnvelope(text, pin.toCharArray())
        if (env == null) {
            toast("导入失败：密码错误或文件损坏")
            return
        }
        val n = repo.replaceAll(env.first)
        applySettings(env.second)
        refresh()
        toast("已用备份覆盖：$n 条" + if (env.second.isNotEmpty()) " · 设置已还原" else "")
    }

    fun importOtpAuthText(text: String) {
        val list = repo.parseOtpAuthList(text)
        if (list.isEmpty()) {
            toast("没找到 otpauth:// 链接")
            return
        }
        val added = repo.mergeAll(list)
        refresh()
        toast("已导入 $added 条")
    }

    /**
     * 从扫码 / 网页抓取 / 相册图片 / 剪贴板拿到的一批密钥入库。
     * 返回真正新增的条数（已存在的会被 mergeAll 去重）。
     */
    fun importItems(items: List<OtpImporter.Item>): Int {
        if (!_state.value.unlocked) {
            toast("请先解锁再导入")
            return 0
        }
        if (items.isEmpty()) {
            toast("没识别到有效密钥")
            return 0
        }
        val entries = items.map { OtpImporter.toEntry(it.parsed) }
        val added = repo.mergeAll(entries)
        refresh()
        toast(
            when {
                added == 0 -> "这些密钥已经在库里了"
                entries.size == 1 -> "已添加「${entries.first().name.ifBlank { "新令牌" }}」"
                else -> "已添加 $added 条密钥"
            }
        )
        return added
    }

    /** 把任意文本解析后入库，origin 只影响提示文案 */
    fun importAnyText(
        text: String,
        origin: OtpImporter.Origin = OtpImporter.Origin.LINK
    ): Int = importItems(OtpImporter.parse(text, origin))

    // ── 工具 ─────────────────────────────────────────────────

    fun generateSecret(length: Int = 20): String =
        com.yg.keyhub.util.Base32.randomSecret(length)

    /** 生成随机登录密码：大小写字母 + 数字 + 符号，至少各一个 */
    fun generatePassword(length: Int = 20): String =
        com.yg.keyhub.util.PasswordGen.random(length)

    fun previewEntry(): TokenEntry = TokenEntry(
        name = "",
        platformKey = "custom",
        type = EntryType.CODE,
        digits = 6,
        period = 30,
        algo = "SHA1",
        charset = "NUM"
    )

    fun toast(msg: String) {
        _messages.tryEmit(msg)
    }

    private fun loadTheme(): ThemeMode = runCatching {
        ThemeMode.valueOf(settings.getString(K_THEME, ThemeMode.SYSTEM.name)!!)
    }.getOrDefault(ThemeMode.SYSTEM)

    companion object {
        const val FILTER_FAV = "__fav__"
        const val FILTER_LOGIN = "__login__"
        const val FILTER_CODE = "__code__"
        const val FILTER_NOTE = "__note__"
        private const val K_THEME = "theme"
        private const val K_HIDE = "hideCode"
        private const val K_RING = "showRing"
        private const val K_AUTOLOCK = "autoLockMin"
        private const val K_CLIP = "clipClearSec"
    }
}