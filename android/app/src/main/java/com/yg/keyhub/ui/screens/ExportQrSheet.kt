package com.yg.keyhub.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.yg.keyhub.data.TokenEntry
import com.yg.keyhub.ui.theme.LocalPalette
import com.yg.keyhub.ui.theme.Radius
import com.yg.keyhub.ui.theme.Spacing
import com.yg.keyhub.util.OtpExporter

/**
 * 导出二维码弹层：把一条令牌渲染成标准 otpauth 二维码。
 *
 * 用途：
 *  1. **迁移**：换手机时扫一下就能搬到新设备，不用手抄密钥；
 *  2. **互操作**：Aegis / 2FAS / Bitwarden 等都能扫这个码；
 *  3. **分享**：临时给同事用（注意：这等于把密钥交出去了，
 *     所以弹层里明确写了警告）。
 *
 * 二维码内容是完全标准的 `otpauth://` 链接，不加密、不带 App 私有字段，
 * 任何通用认证器都认。
 */
@Composable
fun ExportQrSheet(
    entry: TokenEntry,
    onDismiss: () -> Unit
) {
    val pal = LocalPalette.current
    val ctx = LocalContext.current

    val uri = remember(entry.id) { OtpExporter.toOtpAuth(entry) }

    // 生成二维码位图（黑码白底，保证扫描率；不跟随主题，深色底扫不出来）
    val qr: Bitmap? = remember(uri) {
        uri?.let { content ->
            runCatching {
                val size = 720
                val hints = mapOf(
                    EncodeHintType.MARGIN to 1,
                    EncodeHintType.CHARACTER_SET to "UTF-8"
                )
                val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
                val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                for (x in 0 until size) {
                    for (y in 0 until size) {
                        bmp.setPixel(x, y, if (matrix.get(x, y)) Color.Black.value.toInt() else Color.White.value.toInt())
                    }
                }
                bmp
            }.getOrNull()
        }
    }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(pal.surface, Radius.sheet)
                    .border(1.dp, pal.border, Radius.sheet)
                    .navigationBarsPadding()
                    .padding(Spacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "导出二维码",
                    style = MaterialTheme.typography.titleLarge,
                    color = pal.text
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = entry.name.ifBlank { entry.platform.label },
                    style = MaterialTheme.typography.bodyMedium,
                    color = pal.text3
                )

                Spacer(Modifier.height(Spacing.lg))

                if (qr != null) {
                    // 白底容器：深色主题下也保证二维码可扫
                    Box(
                        modifier = Modifier
                            .size(248.dp)
                            .background(Color.White, RoundedCornerShape(14.dp))
                            .padding(10.dp)
                    ) {
                        Image(
                            bitmap = qr.asImageBitmap(),
                            contentDescription = "otpauth 二维码",
                            modifier = Modifier.size(228.dp)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(248.dp)
                            .background(pal.surfaceHi, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("这条记录无法生成二维码", color = pal.danger, fontSize = 13.sp)
                    }
                }

                Spacer(Modifier.height(Spacing.lg))

                Text(
                    text = "用任意认证器扫这个码即可导入，换机、迁移、换工具都行。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = pal.text2,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(Spacing.md))

                // 安全警告：导出就是交出密钥，必须说清楚
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(pal.danger.copy(alpha = 0.10f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = "⚠️ 二维码里就是你的密钥。给出去等于把这条令牌交给对方，请只在换自己设备时使用。",
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 17.sp),
                        color = pal.danger
                    )
                }

                Spacer(Modifier.height(Spacing.lg))

                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    BottomBtn(
                        text = "复制链接",
                        modifier = Modifier.weight(1f),
                        primary = false
                    ) {
                        uri?.let {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("otpauth", it))
                        }
                    }
                    BottomBtn(
                        text = "分享图片",
                        modifier = Modifier.weight(1f),
                        primary = true
                    ) {
                        shareQr(ctx, qr, entry.name.ifBlank { "令牌" })
                    }
                }

                Spacer(Modifier.height(10.dp))

                BottomBtn(
                    text = "关闭",
                    modifier = Modifier.fillMaxWidth(),
                    primary = false
                ) { onDismiss() }
            }
        }
    }
}

/** 把二维码位图通过系统分享面板发出去 */
private fun shareQr(ctx: Context, bmp: Bitmap?, name: String) {
    if (bmp == null) return
    runCatching {
        val dir = java.io.File(ctx.cacheDir, "share")
        dir.mkdirs()
        val f = java.io.File(dir, "keyhub-qr.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val uri = androidx.core.content.FileProvider.getUriForFile(
            ctx, "${ctx.packageName}.fileprovider", f
        )
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "$name · 钥枢导出的验证码二维码")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, "分享二维码").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
private fun BottomBtn(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean,
    onClick: () -> Unit
) {
    val pal = LocalPalette.current
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (primary) pal.accent else pal.surfaceHi)
            .clickable(
                interactionSource = null,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.5.sp
            ),
            color = if (primary) Color.White else pal.text2
        )
    }
}
