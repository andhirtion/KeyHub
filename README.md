# 钥枢 · KeyHub

<div align="center">

**所有令牌，收进同一个枢。**

动态验证码 · 账号密码 · 密钥笔记，一个列表里放完，只存在你的手机上。

![version](https://img.shields.io/badge/version-2.1.0-8b5cf6)
![android](https://img.shields.io/badge/Android-8.0%2B-3ddc84?logo=android&logoColor=white)
![tests](https://img.shields.io/badge/unit%20tests-131%20passed-success)
![backend](https://img.shields.io/badge/backend-none-lightgrey)
![privacy](https://img.shields.io/badge/telemetry-none-blue)

</div>

---

## 这是什么

一个**纯离线**的身份验证器。你的 TOTP 密钥、账号密码、恢复码全部用 AES-256-GCM 加密后存在 App 私有目录，密钥由你的 PIN 经 PBKDF2 派生，只存在于内存。

没有后端、没有账号、没有统计、没有崩溃上报。断网也能出码。

**它和市面上开源认证器的区别在于三件事：**

| | 大多数开源认证器 | 钥枢 KeyHub |
|---|---|---|
| **取码路径** | 打开 App → 解锁 → 找条目（4 步） | 悬浮球 / 磁贴 / 小组件 / 通知栏，4 种方式随时取码 |
| **PIN 防护** | 错就错，可以无限试 | 失败退避阶梯，穷举 100 万组合需十年以上 |
| **截屏泄露** | 默认可截 | 默认拦截截屏 / 录屏 / 最近任务缩略图 |
| **换工具** | 只进不出，被锁死 | 一键导出标准 otpauth，任何认证器都能接 |

---

## 四种「随时取码」方式

这是本项目和同类产品最大的差别：**码不该要求你专门去打开它**。

| 方式 | 场景 | 交互 |
|---|---|---|
| **悬浮球** | 正在登录某个网页 / App，不想切换 | 码钉在屏幕边缘，**点一下复制**，可拖拽，松手自动吸附到侧边 |
| **快捷设置磁贴** | 下拉通知栏顺手一看 | 副标题直接显示 6 位码，点一下复制 |
| **桌面小组件** | 手机放桌上 | 桌面常显，点按打开 App |
| **通知栏常驻** | 挂着不打扰 | 低优先级通知，实时刷新，带「复制」按钮 |

四种都跟随解锁状态：锁定后自动收起 / 显示「未解锁」，不泄露任何码。

---

## 完整功能

### 认证

- **RFC 6238 TOTP**：SHA1 / SHA256 / SHA512，6 或 8 位，周期 15–120 秒
- **RFC 4226 HOTP**：手动计数器，官方测试向量验证
- **Steam Guard** 单独适配（5 位，`23456789BCDFGHJKMNPQRTVWXY`）
- **时间漂移诊断**：验证码对不上时，一键检查手机时钟偏差并给出结论

### 导入导出（双向）

| 通道 | 说明 |
|---|---|
| 扫码 / 相册识别 / 粘贴 | 认 `otpauth://`、裸 Base32、混合文本 |
| 内置浏览器登录 | 五个站点主页，登录后自动抓取页面上的密钥 |
| Google 迁移码 | 手写 protobuf 解析，一次导入整批 |
| **导出二维码** | 详情页一键生成，换机 / 换工具时扫一下 |
| **批量导出 otpauth** | 每行一条链接的 txt，Aegis / 2FAS / Bitwarden 都能吃 |
| **加密整库备份** | 独立密码，含设置项；支持 WebDAV 与本地文件 |

### 安全

- PIN 派生 PBKDF2-SHA256 250 000 次 → AES-256-GCM
- **PIN 暴力破解防护**：五档退避阶梯 + 持久化计数
- **防截屏** `FLAG_SECURE` 默认开
- **指纹 / 面容**：AndroidKeyStore + TEE，密钥不可导出
- **PIN 退避的独立存储**：杀进程、重启手机都不清零

### 其他

- 自定义图标（上传 / 按域名联网抓取，按分辨率选优）
- 自定义背景（1600px JPEG + 降采样 + 遮罩）
- 三种条目类型：动态码 / 账号密码 / 密钥笔记
- 搜索（支持命中高亮与备注摘要）
- 左滑收藏（带阻尼与触感反馈）
- 收藏置顶、平台筛选
- WebDAV 云备份（历史版本 / 8 秒防抖自动备份）
- 应用内更新（多镜像兜底）

---

### 二、PIN 暴力破解防护

这是安全产品最容易被忽略、也最致命的一环。

6 位 PIN 只有 100 万种组合。即使有 250 000 次 PBKDF2（单次约 200ms），脚本在真机上跑几天也能穷举完 —— 如果不做任何限制的话。

钥枢的做法：

```
前 5 次    自由尝试
第 6 次   锁 30 秒
第 7 次   锁 1 分钟
第 8 次   锁 5 分钟
第 9 次   锁 15 分钟
第 10 次  锁 1 小时
第 11 次  锁 4 小时
第 12 次+ 锁 24 小时
```

- 失败计数**持久化**在独立 SharedPreferences，杀进程、重启手机都不清零
- 锁定期间**连 PBKDF2 都不跑**，直接拒绝（顺带防时序探测）
- 用 `commit()` 同步落盘，避免「恰好在写完之前强杀进程」绕过计数
- 成功解锁才清零，杜绝「试几次、等一会、再来几次」的慢速穷举

**前 12 次尝试累计要等 26 小时以上**；按 24 小时一档稳态估算，穷举 100 万组合需要 **2700 年以上**。这两条结论都有单元测试保证。

### 三、防截屏

`FLAG_SECURE` 默认开启：

- 详情页看密码时无法截图
- 无法录屏
- 切到后台后，最近任务列表里不残留验证码缩略图

设置里可以关掉（投屏演示或需要截图分享时）。

### 四、其他

- **RFC 6238 TOTP**：SHA1 / SHA256 / SHA512，6 或 8 位，周期 15–120 秒
- **Steam Guard** 单独适配（5 位，`23456789BCDFGHJKMNPQRTVWXY`）
- **四条导入通道**：扫码 / 相册识别 / 粘贴 / 内置浏览器登录
- **Google Authenticator 迁移码**：手写 protobuf 解析，一次导入整批
- **自定义图标**：上传图片或按域名联网抓取（按分辨率从高到低试）
- **WebDAV 云备份**：测试连接 / 立即备份 / 历史版本 / 8 秒防抖自动备份
- **指纹 / 面容解锁**：AndroidKeyStore + `setUserAuthenticationRequired`，密钥在 TEE
- **左滑收藏**：带阻尼与触感反馈的手势交互

---

## 安全设计

| 环节 | 用的什么 |
|---|---|
| PIN 派生 | PBKDF2-HMAC-SHA256，250 000 次，32 字节随机 salt |
| 数据加密 | AES-256-GCM，每次保存新 12 字节 IV |
| 密钥存放 | 只在内存，锁屏即清（`VaultSession` 同样清空） |
| PIN 防护 | 失败退避阶梯，持久化计数，锁定期间不跑 KDF |
| 截屏防护 | `FLAG_SECURE`，默认开 |
| 指纹 | AndroidKeyStore AES + `setUserAuthenticationRequired(true)` |
| 本地文件 | `files/vault.bin`（密文）、`files/icons/`、`files/background.jpg` |
| 联网行为 | 仅三处：检查更新、内置浏览器登录、WebDAV 备份，全部用户主动触发 |
| 数据外传 | 没有后端、没有统计、没有崩溃上报 |

**边界说明**：这不是能对抗已 root 设备的方案。解锁期间密钥必然存在于内存，系统级恶意软件能读到。它防的是「手机丢了、被人翻相册、App 数据被别的 App 读」这一类。

---

## 界面

<div align="center">
<img src="docs/shots/lock.png" width="200" alt="锁屏">
<img src="docs/shots/home.png" width="200" alt="主界面">
<img src="docs/shots/list.png" width="200" alt="令牌列表">
<img src="docs/shots/icon-masks.png" width="200" alt="图标在三种遮罩下的效果">
</div>

设计取向：**焦点 + 静默**。主入口用一块宽卡承载唯一视觉焦点，其余收成紧凑列表行；光晕只留一处且克制；按压回缩去掉弹簧感。深色与浅色两套主题共用同一套设计令牌（`ui/theme/Tokens.kt`）。

---

## 安装

| 方式 | 说明 |
|---|---|
| **GitHub Releases** | 下载 `KeyHub-*.apk` 直接安装 |
| **自己构建** | 见下方「构建」 |

需要 Android 8.0（API 26）以上。

> 首次安装要给一次「安装未知应用」权限。

---

## 构建

### 环境

| 组件 | 版本 |
|---|---|
| JDK | 17 |
| Android SDK | platform 35 / build-tools 35.0.0 |
| Gradle | 8.11.1（wrapper 已入库） |
| AGP / Kotlin | 8.7.3 / 2.0.21 |
| Compose BOM | 2024.12.01 |

### 命令

```bash
cd android

# 单元测试
./gradlew :app:testReleaseUnitTest

# 打 release 包
./gradlew :app:assembleRelease
```

产物：`android/app/build/outputs/apk/release/app-release.apk`

Windows 下用 `gradlew.bat`。国内网络建议在 `settings.gradle.kts` 里保留阿里云镜像（已配好）。

### CI

`.github/workflows/build.yml` 在每次 push 到 `main` 时自动跑 131 项单测 + 打 release 包，并把 APK 作为 artifact 上传。

### 签名

`android/keystore/keyhub.jks` 本地保存，**不入公开仓库**。`build.gradle.kts` 优先用它，缺失时退回本机 debug 签名。

> ⚠️ 这把 keystore 不能换。换了签名，所有已装用户都得卸载重装。

---

## 单元测试：131 项

| 测试类 | 项数 | 覆盖 |
|---|---|---|
| `CoreLogicTest` | 23 | TOTP / Base32 / 平台表 / 密码生成 / Mac 缓存回归 |
| `LockoutTest` | 17 | PIN 退避阶梯、穷举成本、文案、时间格式化 |
| `UpdaterTest` | 17 | 版本比较、两种清单解析、镜像顺序 |
| `WebDavTest` | 15 | 假 WebDAV 服务器上的 OPTIONS / PUT / 409 回退 / PROPFIND 解析 |
| `OtpImportTest` | 13 | otpauth、migration protobuf、平台猜测 |
| `IconHostTest` | 8 | 图标域名归一化 |
| `HotpExportTest` | 15 | RFC 4226 官方向量、otpauth 导出与往返一致 |
| `SearchHighlightTest` | 12 | 搜索命中区间、区间不重叠、备注摘要截断 |
| `TimeDriftTest` | 13 | 漂移判定阈值、HTTP Date 解析、端到端偏差 |

几条值得一看的：

- `前 12 次尝试累计等待超过 26 小时` —— 退避阶梯的真实成本
- `穷举 100 万种组合的总耗时超过十年` —— 攻击面结论
- `totp_manyDistinctSecrets_allMatchReference` —— 300 条不同密钥逐个与无缓存参考实现比对，防止 Mac 缓存串用

---

## 目录结构

```
KeyHub/
├── android/
│   ├── app/src/main/java/com/yg/keyhub/
│   │   ├── MainActivity.kt            单 Activity + FLAG_SECURE
│   │   ├── KeyHubApp.kt               根 Composable：主题、导航、弹层、开屏
│   │   ├── VaultViewModel.kt          全部状态与方法
│   │   ├── data/
│   │   │   ├── VaultSession.kt        进程级解锁会话（供磁贴读取）
│   │   │   ├── VaultRepository.kt     密文读写、备份 v1/v2 兼容
│   │   │   ├── Totp.kt                RFC 6238 / Steam
│   │   │   ├── OtpImporter.kt         otpauth / 裸 Base32 / 混合文本
│   │   │   ├── OtpMigration.kt        Google migration protobuf
│   │   │   ├── WebDav.kt              WebDAV 客户端
│   │   │   ├── Platforms.kt           内置平台 + 别名表
│   │   │   └── TokenEntry.kt          条目模型
│   │   ├── security/
│   │   │   ├── LockoutPolicy.kt       PIN 退避策略（纯函数，可直测）
│   │   │   ├── LockoutStore.kt        失败计数持久化
│   │   │   ├── VaultCrypto.kt         PBKDF2 + AES-GCM
│   │   │   └── BiometricVault.kt      AndroidKeyStore + BiometricPrompt
│   │   ├── tile/
│   │   │   └── TokenTileService.kt    快捷设置磁贴
│   │   ├── update/Updater.kt          多源版本检查 + 应用内更新
│   │   ├── util/                      Base32 / PasswordGen / QrDecoder / IconStore
│   │   └── ui/
│   │       ├── components/            TokenCard / SwipeReveal / PinPad / RingProgress / Motion
│   │       ├── screens/               Splash / Lock / Home / Vault / Detail / Editor / ...
│   │       └── theme/                 Color / Type / Theme / Tokens
│   └── app/src/test/                  9 个测试类，131 项
├── docs/version.json                  版本清单（检查更新的首选源）
├── shots/                             界面截图
└── tools/                             构建与图标脚本
```

---

## 常见问题

**Q：忘了 PIN 怎么办？**
数据是用 PIN 派生的密钥加密的，忘了就解不开。有备份的话：卸载重装 → 建新库 → 导入备份（备份密码要对）。

**Q：验证码不对？**
先看手机时间是否自动同步（TOTP 依赖系统时间）；再确认周期是 30 还是 60 秒；Steam 必须选 Steam 平台（5 位）。

**Q：磁贴不显示码？**
磁贴只显示「优先收藏的第一条动态码」。未解锁时显示「未解锁」。请确保有至少一条 CODE 类型条目并已解锁。

**Q：为什么有的平台抓不到已有密钥？**
各平台设计上就不允许事后读回：GitHub 只在首次设置时显示一次 secret，Google / Microsoft 只显示「已设置」。**拿到密钥的唯一时机是首次绑定那一刻**。

**Q：卸载会丢数据吗？**
会。卸载即删 App 私有目录；覆盖安装（同签名）不会。重要数据先配 WebDAV 或导出文件。

---

## 更新日志

### v2.0.0 — 更名钥枢，重构界面，补齐安全短板

- **更名钥枢 / KeyHub**，包名 `com.yg.keyhub`
- **新图标**：中心钥匙孔 + 三道向心弧，表达「枢」；矢量自适应图标，支持 monochrome
- **开屏动画**：Logo 弹入 → 光晕扩散 → 中英文名依次浮现 → 退场，约 1.55 秒
- **快捷设置磁贴**：下拉通知栏一键看码 / 复制，按周期边界精确刷新
- **PIN 暴力破解防护**：五档退避阶梯 + 持久化计数，新增 17 项单测
- **防截屏**：`FLAG_SECURE` 默认开启，可在设置关闭
- **界面重构**：主界面改为「焦点 + 静默」结构，新增设计令牌层 `Tokens.kt`
- **左滑收藏**：带阻尼、阈值触感反馈的手势
- **修 3 个真 bug**：
  - `Totp` 的 Mac 缓存用 32 位哈希做键，碰撞会串用别的密钥 → 算出错误验证码
  - `mergeAll` 判重不分类型，两条笔记会被误判重复而丢弃
  - `BuildConfig` 未启用
- **131 项单测全过**，新增 GitHub Actions CI

### v1.7.3 及更早

见 [README_v1.7.3_backup.md](README_v1.7.3_backup.md)。

---

<div align="center">

**钥枢 KeyHub** · 所有令牌，只在你手里

</div>
