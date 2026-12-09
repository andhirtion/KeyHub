package com.yg.keyhub.util

import com.yg.keyhub.data.EntryType
import com.yg.keyhub.data.TokenEntry
import java.net.URLEncoder

/**
 * 把条目导出成标准的 `otpauth://` 链接。
 *
 * 这个功能的意义是**「不锁死用户」**：
 * 一个认证器如果只能导入不能导出，用户一旦想换工具就得手工重建所有令牌。
 * 导出成 otpauth 是行业通用格式，Aegis / andOTP / 2FAS / Bitwarden
 * 都能直接导入。
 *
 * 同时这也让「手机坏了但还有备份」变成可能 ——
 * 扫一下二维码就能把整批令牌搬到新机。
 */
object OtpExporter {

    /**
     * 单条导出。
     * 格式遵循 Key Uri Format：
     * otpauth://totp/{issuer}:{account}?secret=...&issuer=...&algorithm=...&digits=...&period=...
     */
    fun toOtpAuth(entry: TokenEntry): String? {
        // 只有 CODE 类型才有意义
        if (entry.type != EntryType.CODE) return null
        if (entry.secret.isBlank()) return null

        val issuer = entry.name.ifBlank { entry.platform.label }
        val account = entry.account.ifBlank { "user" }

        // Steam 用特殊 scheme，其余走标准 totp
        val isSteam = entry.platformKey == "steam" || entry.charset == "STEAM"
        val type = if (isSteam) "steam" else "totp"

        val label = enc("$issuer:$account")

        val sb = StringBuilder("otpauth://$type/$label")
        sb.append("?secret=").append(entry.secret)
        sb.append("&issuer=").append(enc(issuer))

        if (!isSteam) {
            sb.append("&algorithm=").append(entry.algo.uppercase())
            sb.append("&digits=").append(entry.digits)
            sb.append("&period=").append(entry.period)
        } else {
            sb.append("&digits=").append(5)
        }

        return sb.toString()
    }

    /** 批量导出：每行一条链接，可直接粘进任何支持批量导入的工具 */
    fun toOtpAuthList(entries: List<TokenEntry>): String =
        entries.mapNotNull { toOtpAuth(it) }.joinToString("\n")

    private fun enc(s: String): String =
        runCatching { URLEncoder.encode(s, "UTF-8").replace("+", "%20") }.getOrDefault(s)
}
