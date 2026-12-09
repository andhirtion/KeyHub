package com.yg.keyhub

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yg.keyhub.data.OtpImporter

/**
 * 单 Activity 宿主。全部界面走 Compose。
 *
 * 额外职责：接收从浏览器 / 其他应用点开的 otpauth:// 与 otpauth-migration:// 链接，
 * 直接导入到令牌库（需已解锁）。
 */
class MainActivity : FragmentActivity() {

    private var pendingUri by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 防截屏 / 防录屏 / 防最近任务列表缩略图泄露验证码与密码。
        // 设置里可关掉（某些用户需要截图分享或投屏演示）。
        applySecureFlag()
        enableEdgeToEdge()
        pendingUri = intent?.data?.toString()
        setContent {
            val vm: VaultViewModel = viewModel()
            KeyHubApp(vm)
            ConsumePendingUri(vm)
        }
    }

    override fun onResume() {
        super.onResume()
        // 设置项可能被改过，每次回到前台重新对齐一次
        applySecureFlag()
    }

    /** FLAG_SECURE 开关：读设置，默认开（debug 包默认关，方便截图调试） */
    private fun applySecureFlag() {
        val prefs = getSharedPreferences("tokenvault_settings", MODE_PRIVATE)
        val allowShot = prefs.getBoolean("allow_screenshot", BuildConfig.DEBUG)
        if (allowShot) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingUri = intent.data?.toString()
    }

    @Composable
    private fun ConsumePendingUri(vm: VaultViewModel) {
        LaunchedEffect(pendingUri) {
            val uri = pendingUri ?: return@LaunchedEffect
            pendingUri = null
            vm.importAnyText(uri, OtpImporter.Origin.LINK)
        }
    }
}