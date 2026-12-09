package com.yg.keyhub.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.yg.keyhub.data.DisplayPrefs
import com.yg.keyhub.data.TokenEntry
import com.yg.keyhub.ui.theme.LocalPalette
import com.yg.keyhub.ui.theme.Radius
import com.yg.keyhub.ui.theme.Spacing

/**
 * 选择「悬浮球 / 通知栏显示哪一个令牌」。
 *
 * 三种模式，按用户的真实需求来分：
 *  - **自动**：不想管，让 App 自己挑（收藏优先）—— 大多数人的选择
 *  - **固定**：只关心一个账号（比如公司 VPN），钉死它
 *  - **轮换**：有好几个常用账号，让它们轮流出现
 *
 * 之前这个逻辑是硬编码的，用户完全没法改。现在给了显式控制。
 */
@Composable
fun DisplayPickerDialog(
    codes: List<TokenEntry>,
    mode: DisplayPrefs.Mode,
    pinnedId: String,
    onDismiss: () -> Unit,
    onApply: (DisplayPrefs.Mode, String) -> Unit
) {
    val pal = LocalPalette.current

    var selMode by remember { mutableStateOf(mode) }
    var selId by remember { mutableStateOf(pinnedId) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(pal.surface, androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                .border(1.dp, pal.border, androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                .padding(Spacing.xl)
        ) {
            Text(
                text = "显示哪个令牌",
                style = MaterialTheme.typography.titleLarge,
                color = pal.text
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "悬浮球、通知栏、磁贴、桌面小组件都用这个设置",
                style = MaterialTheme.typography.bodyMedium,
                color = pal.text3
            )

            Spacer(Modifier.height(Spacing.lg))

            // ── 三种模式 ──────────────────────────────
            ModeRow(
                title = "自动",
                desc = "优先收藏的，没有就取第一条",
                selected = selMode == DisplayPrefs.Mode.AUTO
            ) { selMode = DisplayPrefs.Mode.AUTO }

            Spacer(Modifier.height(8.dp))

            ModeRow(
                title = "固定某一条",
                desc = if (codes.isEmpty()) "还没有动态码" else "只显示你选的这一条",
                selected = selMode == DisplayPrefs.Mode.PINNED,
                enabled = codes.isNotEmpty()
            ) { selMode = DisplayPrefs.Mode.PINNED }

            // 选「固定」时展开条目列表
            if (selMode == DisplayPrefs.Mode.PINNED && codes.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(Radius.sm))
                        .background(pal.surfaceHi)
                        .padding(vertical = 4.dp)
                ) {
                    items(codes) { e ->
                        val picked = e.id == selId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selId = e.id }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (picked) pal.accent
                                        else pal.border
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (picked) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = androidx.compose.ui.graphics.Color.White,
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.size(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = e.name.ifBlank { e.platform.label },
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = pal.text,
                                    maxLines = 1
                                )
                                if (e.account.isNotBlank()) {
                                    Text(
                                        text = e.account,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = pal.text3,
                                        maxLines = 1
                                    )
                                }
                            }
                            if (e.favorite) {
                                Text(
                                    text = "收藏",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = pal.warning
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            ModeRow(
                title = "轮换",
                desc = "在收藏的条目间每个周期换一条",
                selected = selMode == DisplayPrefs.Mode.ROTATE,
                enabled = codes.isNotEmpty()
            ) { selMode = DisplayPrefs.Mode.ROTATE }

            Spacer(Modifier.height(Spacing.xl))

            // ── 操作 ──────────────────────────────────
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                DialogBtn("取消", Modifier.weight(1f), false) { onDismiss() }
                DialogBtn("确定", Modifier.weight(1f), true) {
                    // 选固定但没挑条目：退回自动，避免出现「固定但没目标」
                    if (selMode == DisplayPrefs.Mode.PINNED && selId.isBlank()) {
                        onApply(DisplayPrefs.Mode.AUTO, "")
                    } else {
                        onApply(selMode, selId)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeRow(
    title: String,
    desc: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val pal = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(Radius.md))
            .background(
                if (selected) pal.accent.copy(alpha = 0.12f) else pal.surfaceHi
            )
            .border(
                1.dp,
                if (selected) pal.accent.copy(alpha = 0.55f) else pal.border,
                androidx.compose.foundation.shape.RoundedCornerShape(Radius.md)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(17.dp)
                .clip(CircleShape)
                .border(
                    1.5.dp,
                    if (selected) pal.accent else pal.borderHi,
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Box(
                    Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(pal.accent)
                )
            }
        }
        Spacer(Modifier.size(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp
                ),
                color = if (enabled) pal.text else pal.text3
            )
            Text(
                text = desc,
                style = MaterialTheme.typography.labelSmall,
                color = pal.text3
            )
        }
    }
}

@Composable
private fun DialogBtn(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean,
    onClick: () -> Unit
) {
    val pal = LocalPalette.current
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(Radius.md))
            .background(if (primary) pal.accent else pal.surfaceHi)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.SemiBold
            ),
            color = if (primary) androidx.compose.ui.graphics.Color.White else pal.text2
        )
    }
}
