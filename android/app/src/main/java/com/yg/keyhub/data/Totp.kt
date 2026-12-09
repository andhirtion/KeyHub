package com.yg.keyhub.data

import com.yg.keyhub.util.Base32
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

/**
 * TOTP (RFC 6238) 与 Steam Guard 的实现。
 *
 * 全部本地计算：HmacSHA* → 动态截断 → 取模。Steam 用 5 位 26 字符表。
 */
object Totp {

    data class Result(
        val code: String,
        val remaining: Int,
        val period: Int,
        val progress: Float
    )

    private val macCache = HashMap<String, Mac>()

    /**
     * 缓存 Mac 实例以复用 HMAC 的初始化开销。
     *
     * ⚠️ 缓存键必须能**唯一**确定密钥内容。这里之前用的是
     * `algo + ":" + key.contentHashCode()`，而 contentHashCode 是 32 位哈希：
     * 两把不同密钥撞到同一个值时，会拿到**属于另一把密钥**的 Mac，
     * 导致算出完全错误的验证码。改用密钥本身的 Base64 作为键，无碰撞风险。
     */
    private fun mac(algo: String, key: ByteArray): Mac {
        val cacheKey = algo + ":" + java.util.Base64.getEncoder().encodeToString(key)
        macCache[cacheKey]?.let { return it }
        val m = Mac.getInstance("Hmac$algo")
        m.init(SecretKeySpec(key, "Hmac$algo"))
        if (macCache.size > 32) macCache.clear()
        macCache[cacheKey] = m
        return m
    }

    /** 计算指定时间戳的验证码；无法解码密钥时返回 null */
    fun generate(
        secret: String,
        timestampMs: Long = System.currentTimeMillis(),
        digits: Int = 6,
        period: Int = 30,
        algo: String = "SHA1",
        charset: String = "NUM"
    ): Result? {
        val key = Base32.decode(secret) ?: return null
        if (key.isEmpty()) return null

        val epochSec = timestampMs / 1000
        val counter = epochSec / period
        val remaining = (period - (epochSec % period)).toInt().coerceIn(1, period)

        val msg = ByteArray(8)
        var c = counter
        for (i in 7 downTo 0) {
            msg[i] = (c and 0xFF).toByte()
            c = c shr 8
        }

        val hash = try {
            mac(algo, key).doFinal(msg)
        } catch (e: Exception) {
            return null
        }

        val offset = (hash[hash.size - 1].toInt() and 0x0F)
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)

        val code = when (charset) {
            "STEAM" -> buildString {
                var v = binary
                repeat(5) {
                    append(Platforms.STEAM_CHARS[v % Platforms.STEAM_CHARS.length])
                    v /= Platforms.STEAM_CHARS.length
                }
            }
            else -> {
                val mod = 10.0.pow(digits).toInt()
                (binary % mod).toString().padStart(digits, '0')
            }
        }

        return Result(
            code = code,
            remaining = remaining,
            period = period,
            progress = remaining.toFloat() / period.toFloat()
        )
    }

    /** 解析 otpauth://totp/... 链接 */
    data class Parsed(
        val platformKey: String,
        val label: String,
        val account: String,
        val secret: String,
        val digits: Int,
        val period: Int,
        val algo: String,
        val charsetHint: String = "NUM"
    )

    fun parseOtpAuth(uri: String): Parsed? {
        val text = uri.trim()
        if (!text.startsWith("otpauth://", ignoreCase = true)) return null
        return try {
            val withoutScheme = text.substringAfter("://")
            val pathAndQuery = withoutScheme.substringAfter('/', "")
            val path = pathAndQuery.substringBefore('?')
            val query = pathAndQuery.substringAfter('?', "")

            val params = query.split('&').mapNotNull {
                val i = it.indexOf('=')
                if (i <= 0) null
                else it.substring(0, i).lowercase() to
                    java.net.URLDecoder.decode(it.substring(i + 1), "UTF-8")
            }.toMap()

            val secret = params["secret"] ?: return null
            val label = java.net.URLDecoder.decode(path, "UTF-8")
            val issuerRaw = params["issuer"]
            val issuer = issuerRaw?.takeIf { it.isNotBlank() } ?: label.substringBefore(':')
            val account = if (label.contains(':')) label.substringAfter(':') else label

            val platform = Platforms.guess(issuer)
            val type = withoutScheme.substringBefore('/').lowercase()
            val charset = if (type == "steam" || platform.key == "steam") "STEAM" else "NUM"

            Parsed(
                platformKey = platform.key,
                label = issuer.trim(),
                account = account.trim(),
                secret = Base32.normalize(secret),
                digits = params["digits"]?.toIntOrNull()
                    ?: if (charset == "STEAM") 5 else platform.digits,
                period = params["period"]?.toIntOrNull() ?: platform.period,
                algo = params["algorithm"]?.uppercase() ?: platform.algo,
                charsetHint = charset
            )
        } catch (e: Exception) {
            null
        }
    }

    /** 把验证码按 3+3 / 4+4 / 2+3 分组 */
    fun format(code: String): String = when (code.length) {
        6 -> code.substring(0, 3) + " " + code.substring(3)
        8 -> code.substring(0, 4) + " " + code.substring(4)
        5 -> code.substring(0, 2) + " " + code.substring(2)
        else -> code
    }

    // ── HOTP（RFC 4226）──────────────────────────────────────
    //
    // 与 TOTP 的唯一区别：计数器来源不是「时间 / 周期」而是用户手动递增。
    // 算法内核（HMAC → 动态截断 → 取模）完全相同，所以复用同一段逻辑。
    //
    // 用在少数还在用 HOTP 的服务上（部分老式 VPN、企业内网门户）。
    // 之前 OtpMigration 遇到 HOTP 会直接跳过，现在能真正进来。

    /** 按给定计数器算 HOTP */
    fun hotp(
        secret: String,
        counter: Long,
        digits: Int = 6,
        algo: String = "SHA1"
    ): String? {
        val key = Base32.decode(secret) ?: return null
        if (key.isEmpty()) return null
        if (digits !in 6..8) return null

        val msg = ByteArray(8)
        var c = counter
        for (i in 7 downTo 0) {
            msg[i] = (c and 0xFF).toByte()
            c = c shr 8
        }

        val hash = try {
            mac(algo, key).doFinal(msg)
        } catch (e: Exception) {
            return null
        }

        val offset = (hash[hash.size - 1].toInt() and 0x0F)
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)

        val mod = 10.0.pow(digits).toInt()
        return (binary % mod).toString().padStart(digits, '0')
    }

    /** HOTP 计数器未来可能溢出到负数，这里统一钳到非负 */
    fun normalizeCounter(counter: Long): Long = counter.coerceIn(0L, Long.MAX_VALUE / 2)
}