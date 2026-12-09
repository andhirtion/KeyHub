package com.yg.keyhub

import com.yg.keyhub.data.EntryType
import com.yg.keyhub.data.TokenEntry
import com.yg.keyhub.data.Totp
import com.yg.keyhub.util.OtpExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * HOTP（RFC 4226）与 otpauth 导出的行为测试。
 *
 * HOTP 用 RFC 4226 附录 D 的**官方测试向量**做交叉校验 ——
 * 算法错一位就会全挂，所以这组断言等价于「和标准实现一致」。
 */
class HotpExportTest {

    // RFC 4226 的种子是 ASCII "12345678901234567890"
    private val secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"

    // ── RFC 4226 官方测试向量 ────────────────────────────────

    @Test
    fun `RFC4226 官方测试向量 计数器 0 到 9`() {
        val expected = listOf(
            "755224", "287082", "359152",
            "969429", "338314", "254676",
            "287922", "162583", "399871", "520489"
        )
        expected.forEachIndexed { counter, want ->
            val got = Totp.hotp(secret, counter.toLong())
            assertEquals("counter=$counter", want, got)
        }
    }

    @Test
    fun `HOTP 不同计数器得到不同结果`() {
        val codes = (0L..9L).mapNotNull { Totp.hotp(secret, it) }
        assertEquals(10, codes.size)
        assertEquals("计数器不同结果不应重复", 10, codes.distinct().size)
    }

    @Test
    fun `HOTP 相同计数器是确定的`() {
        val a = Totp.hotp(secret, 42L)
        val b = Totp.hotp(secret, 42L)
        assertEquals(a, b)
    }

    @Test
    fun `HOTP 支持 8 位`() {
        val code = Totp.hotp(secret, 0L, digits = 8)
        assertNotNull(code)
        assertEquals(8, code!!.length)
        // 8 位应以 6 位的值为后缀（同一 binary 取模的必然结果）
        assertTrue("8 位应包含 6 位的末尾数字", code.endsWith(Totp.hotp(secret, 0L)!!))
    }

    @Test
    fun `HOTP 无效密钥返回 null`() {
        assertNull(Totp.hotp("", 0L))
        assertNull(Totp.hotp("!!!!", 0L))
    }

    @Test
    fun `HOTP 非法位数返回 null`() {
        assertNull(Totp.hotp(secret, 0L, digits = 3))
        assertNull(Totp.hotp(secret, 0L, digits = 12))
    }

    @Test
    fun `HOTP 计数器归一化不为负`() {
        assertEquals(0L, Totp.normalizeCounter(-5L))
        assertEquals(42L, Totp.normalizeCounter(42L))
        assertTrue(Totp.normalizeCounter(Long.MAX_VALUE) > 0)
    }

    // ── otpauth 导出 ────────────────────────────────────────

    private fun codeEntry(
        name: String = "GitHub",
        account: String = "yg@example.com",
        platform: String = "github"
    ) = TokenEntry(
        type = EntryType.CODE,
        platformKey = platform,
        name = name,
        account = account,
        secret = "JBSWY3DPEHPK3PXP",
        digits = 6,
        period = 30,
        algo = "SHA1"
    )

    @Test
    fun `导出标准 totp 链接`() {
        val uri = OtpExporter.toOtpAuth(codeEntry())
        assertNotNull(uri)
        assertTrue(uri!!.startsWith("otpauth://totp/"))
        assertTrue("必须带 secret", uri.contains("secret=JBSWY3DPEHPK3PXP"))
        assertTrue("必须带 issuer", uri.contains("issuer=GitHub"))
        assertTrue(uri.contains("algorithm=SHA1"))
        assertTrue(uri.contains("digits=6"))
        assertTrue(uri.contains("period=30"))
    }

    @Test
    fun `导出的链接能被自己重新解析回来`() {
        // 往返一致性：导出的东西必须能被 App 自己的解析器认出来，
        // 否则「导出再导入」这条迁移路径就是坏的。
        val origin = codeEntry()
        val uri = OtpExporter.toOtpAuth(origin)!!
        val back = Totp.parseOtpAuth(uri)
        assertNotNull("自己导出的链接必须自己能解析", back)
        assertEquals(origin.secret, back!!.secret)
        assertEquals(origin.account, back.account)
        assertEquals(6, back.digits)
        assertEquals(30, back.period)
        assertEquals("SHA1", back.algo)
    }

    @Test
    fun `Steam 条目导出 steam scheme`() {
        val steam = TokenEntry(
            type = EntryType.CODE,
            platformKey = "steam",
            name = "Steam",
            account = "yg_steam",
            secret = "JBSWY3DPEHPK3PXP",
            digits = 5,
            charset = "STEAM"
        )
        val uri = OtpExporter.toOtpAuth(steam)
        assertNotNull(uri)
        assertTrue("Steam 应走 steam:// scheme: $uri", uri!!.startsWith("otpauth://steam/"))
    }

    @Test
    fun `账号密码与笔记不导出`() {
        val login = TokenEntry(type = EntryType.LOGIN, name = "X", password = "p")
        val note = TokenEntry(type = EntryType.NOTE, name = "Y", note = "n")
        assertNull(OtpExporter.toOtpAuth(login))
        assertNull(OtpExporter.toOtpAuth(note))
    }

    @Test
    fun `空密钥不导出`() {
        assertNull(OtpExporter.toOtpAuth(TokenEntry(type = EntryType.CODE, secret = "")))
    }

    @Test
    fun `批量导出只含可导出的条目`() {
        val list = listOf(
            codeEntry(name = "A"),
            TokenEntry(type = EntryType.LOGIN, name = "B"),
            codeEntry(name = "C", account = "c@x.com"),
            TokenEntry(type = EntryType.NOTE, name = "D")
        )
        val text = OtpExporter.toOtpAuthList(list)
        val lines = text.lines().filter { it.isNotBlank() }
        assertEquals("只应有 2 条 CODE", 2, lines.size)
        assertTrue(lines.all { it.startsWith("otpauth://") })
    }

    @Test
    fun `特殊字符会被正确编码`() {
        val e = codeEntry(name = "腾讯 云", account = "a+b@x.com")
        val uri = OtpExporter.toOtpAuth(e)!!
        // 空格与加号不能原样出现，否则解析会错位
        assertTrue("不应含裸空格: $uri", !uri.contains(" "))
        assertTrue("加号应编码", !uri.contains("a+b"))
        // 但要能被解析回来
        val back = Totp.parseOtpAuth(uri)
        assertNotNull(back)
        assertEquals("a+b@x.com", back!!.account)
    }
}
