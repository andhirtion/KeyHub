# 钥枢 KeyHub

<div align="center">

<img src="docs/shots/hero.png" width="900" alt="钥枢 KeyHub — 一个把两步验证码锁在你自己手机里的 App">

<br>

### 一个不联网、不上传、不需要账号的两步验证器

**动态验证码 · 账号密码 · 密钥笔记，全部加密存在你自己的手机里**

[![Version](https://img.shields.io/badge/version-2.1.3-8b5cf6?style=flat-square)](https://github.com/andhirtion/KeyHub/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3ddc84?style=flat-square&logo=android&logoColor=white)](https://github.com/andhirtion/KeyHub/releases/latest)
[![Tests](https://img.shields.io/badge/tests-153%20passed-success?style=flat-square)](#工程质量)
[![Backend](https://img.shields.io/badge/backend-none-lightgrey?style=flat-square)](#安全设计)
[![Telemetry](https://img.shields.io/badge/telemetry-none-blue?style=flat-square)](#安全设计)

**[⬇ 下载 APK](https://github.com/andhirtion/KeyHub/releases/latest)** · **[看截图](#界面)** · **[自己构建](#构建)**

</div>

---

## 30 秒看懂这是什么

登录网站时，除了密码，很多服务还要你输一个 **6 位数字**，每 30 秒变一次。这就是两步验证（2FA），你的银行、GitHub、微信、游戏账号可能都开着。

这个数字由手机上的 App 生成。**钥枢就是那个 App。**

```
你要输入的：  285 417          ← 每 30 秒自动换一次
由什么算出来：  一把密钥 + 当前时间
密钥存在哪：   你的手机里，AES-256 加密
```

**为什么不用 Google Authenticator：**

| | Google Authenticator 等主流工具 | 钥枢 KeyHub |
|---|---|---|
| 数据存在哪 | 云端（需登录 Google 账号） | **只在你手机里，不上传** |
| 要不要账号 | 要 | **不要** |
| 取码要几步 | 打开 App → 解锁 → 找条目（4 步） | **悬浮球 / 通知栏 / 桌面 / 磁贴，1 步** |
| PIN 能被暴力破解吗 | 能，无限试 | **不能，退避锁定，穷举需十年** |
| 能截图泄露吗 | 能 | **默认拦截** |
| 想换别的工具 | 难 | **一键导出标准格式** |

---

## 四种取码方式

这是钥枢和同类产品最大的不同：**码不该要求你专门打开它**。

<div align="center">
<img src="docs/shots/four-ways.png" width="820" alt="四种取码方式">
</div>

**使用场景举例：**

- 你在电脑上登录某个网站，手机弹出验证码输入框 → **悬浮球就在屏幕边上，点一下复制**
- 你在外面排队，想看某个账号的码 → **下拉通知栏，磁贴里就是**
- 手机放桌上，要给别人报个码 → **桌面小组件直接显示**

### 悬浮球的操作

悬浮球是胶囊形，左侧是**令牌的品牌图标**（和列表里完全一致：Google 四色 G、GitHub、Steam、自定义钥匙，或你自己上传的图标），右侧是 6 位码。

| 动作 | 行为 |
|---|---|
| **单击** | 复制当前验证码 |
| **拖动** | 移动位置，松手自动吸附到最近的左右边缘 |
| **拖到底部 ✕** | 在这块区域松手即隐藏悬浮球 |
| **长按** | 弹出菜单：复制 / **换个令牌** / 隐藏 |

「换个令牌」是**即时切换**：弹出的列表里点任意一条，悬浮球立刻换成那条（图标和码一起变），同时写进设置，通知栏同步更新。全程不用离开当前界面。

验证码每 30 秒自动换，悬浮球跟着换 —— 靠的是对齐周期边界精确刷新，不是轮询。

四种方式都跟随解锁状态。锁定后自动收起或显示「已锁定」，**不泄露任何码**。

---

## 界面

<div align="center">

<table>
<tr>
<td align="center"><img src="docs/shots/lock.png" width="200"><br><sub>锁屏：PIN / 指纹</sub></td>
<td align="center"><img src="docs/shots/home.png" width="200"><br><sub>主页：四个入口</sub></td>
<td align="center"><img src="docs/shots/list.png" width="200"><br><sub>令牌列表</sub></td>
</tr>
</table>

<img src="docs/shots/icon-masks.png" width="560" alt="图标在圆/方/水滴遮罩下的效果">
<br><sub>自适应图标：任何厂商的遮罩都不会裁到主体</sub>

</div>

---

## 功能一览

### 生成验证码

- **标准 TOTP**（RFC 6238）：SHA1 / SHA256 / SHA512，6 或 8 位，周期 15–120 秒
- **HOTP**（RFC 4226）：手动计数器版本
- **Steam Guard** 专门适配：5 位，用 Steam 自己的字符表
- 列表每 30 秒自动换码，详情页有大号验证码和倒计时环
- 换码时有淡入上滑动效，不是硬切

### 把已有令牌搬进来

| 方式 | 说明 |
|---|---|
| 扫二维码 | 对着电脑屏幕扫 `otpauth://` 二维码 |
| 从相册选图 | 截图里的二维码也能识别 |
| 粘贴文本 | 支持链接、裸密钥、混合文本一次抓多条 |
| 内置浏览器 | 登录 Google / Microsoft / GitHub / Steam / Telegram，自动抓取页面上的密钥 |
| Google 迁移码 | 解析 `otpauth-migration://`，一次导入全部账号 |

### 搬出去（不被锁死）

| 方式 | 用途 |
|---|---|
| 导出二维码 | 换手机时扫一下 |
| 批量导出 | txt 文件，每行一条 `otpauth://`，**Aegis / 2FAS / Bitwarden 都能导入** |
| 加密整库备份 | 独立密码，含所有设置，存文件或传 WebDAV |

> 大多数认证器只进不出。钥枢把导出做成一等功能——用户随时能走，这反而是留下他们的理由。

### 三种条目类型

| 类型 | 存什么 | 列表显示 |
|---|---|---|
| 动态码 | TOTP 密钥 | 6 位数字 + 倒计时环 |
| 账号密码 | 账号、密码、备注 | 账号 + 打码密码 |
| 密钥笔记 | 恢复码、助记词、Wi-Fi 密码 | 标题 + 摘要 |

混在同一个列表，用类型标签和筛选胶囊区分。

### 其他

- **自定义图标**：从相册传，或填域名自动抓取（按分辨率从高到低选优）
- **自定义背景**：1600px JPEG + 降采样 + 半透明遮罩保证文字可读
- **搜索**：命中位置高亮，命中在备注里也能看见原因
- **左滑收藏**：带阻尼和触感反馈
- **WebDAV 云备份**：坚果云 / Nextcloud / Alist，支持历史版本和 8 秒防抖自动备份
- **应用内更新**：多镜像兜底，断一个换下一个
- **时间校准**：验证码对不上时，一键检查手机时钟偏差

---

## 安全设计

这是本项目的核心。存储密码的 App，安全性不是附加功能，而是它的全部存在理由。

### 数据怎么存的

```
你的 PIN
  ↓ PBKDF2-HMAC-SHA256，250 000 次迭代 + 32 字节随机盐
256 位加密密钥（只存在于内存）
  ↓ AES-256-GCM，每次保存新的 12 字节 IV
加密后的密文 → App 私有目录
```

- 密钥**从不落盘**，锁屏即清（`VaultSession` 一并清空）
- GCM 自带认证，密文被篡改会解密失败而不是返回垃圾数据
- PIN 本身不做任何校验存储——**解不开密文就是密码错**

### PIN 暴力破解防护

6 位 PIN 只有 100 万种组合。即使有 250 000 次 PBKDF2（单次约 200 ms），脚本在真机跑几天也能穷举完——**如果不做任何限制的话**。

钥枢的退避阶梯：

| 失败次数 | 锁定时间 |
|---|---|
| 1–5 | 不锁定 |
| 6 | 30 秒 |
| 7 | 1 分钟 |
| 8 | 5 分钟 |
| 9 | 15 分钟 |
| 10 | 1 小时 |
| 11 | 4 小时 |
| 12+ | 24 小时 |

- 失败计数**持久化**在独立存储，杀进程、重启手机都不清零
- 锁定期间**连密钥派生都不执行**，直接拒绝
- 用同步写入保证「等它写盘时强杀进程」也绕不过
- 只有成功解锁才清零

**结论**：前 12 次尝试累计要等 26 小时以上；按 24 小时一档估算，穷举 100 万组合需要 **2700 年**。这两条都有单元测试保证。

### 其他防护

| 防护 | 做法 |
|---|---|
| 截屏泄露 | `FLAG_SECURE` 默认开启，禁止截图/录屏，最近任务不显示内容 |
| 指纹 | AndroidKeyStore 生成「必须用户认证才能使用」的 AES 密钥，密钥在 TEE 硬件安全区 |
| 换指纹失效 | `setInvalidatedByBiometricEnrollment(true)`，换指纹后旧密钥自动作废 |
| 悬浮球/通知 | 锁定即收起，不显示任何码 |

### 边界说明

钥枢**不能对抗已 root 的设备**。解锁期间密钥必然存在于内存，系统级恶意软件能读到。

它防的是：手机丢了 / 被人翻相册 / App 数据被别的 App 读 / 有人试你的 PIN。

### 联网行为

只有三处，全部由你主动触发：

1. 检查更新（只读版本号 JSON）
2. 内置浏览器登录（你主动打开某个网站）
3. WebDAV 备份（你配置的服务器）

**没有后端、没有账号、没有统计、没有崩溃上报。断网也能正常出码。**

---

## 工程质量

| 指标 | 数值 |
|---|---|
| 单元测试 | **153 项，全部通过** |
| 测试类 | 11 个 |
| APK 体积 | 2.48 MB |
| 最低版本 | Android 8.0（API 26） |
| 外部依赖 | 无后端、无分析 SDK、无广告 SDK |

### 测试覆盖

| 测试类 | 项数 | 覆盖内容 |
|---|---|---|
| `CoreLogicTest` | 23 | TOTP / Base32 / 密码生成 / 算法正确性 |
| `LockoutTest` | 17 | 退避阶梯、穷举成本、时间格式化 |
| `UpdaterTest` | 17 | 版本比较、清单解析、镜像顺序 |
| `WebDavTest` | 15 | 假服务器上的完整 WebDAV 协议交互 |
| `HotpExportTest` | 15 | **RFC 4226 官方向量**、导出往返一致性 |
| `OtpImportTest` | 13 | otpauth、Google 迁移 protobuf、平台识别 |
| `TimeDriftTest` | 13 | 漂移阈值、HTTP Date 解析 |
| `SearchHighlightTest` | 12 | 命中区间、摘要截断边界 |
| `DisplaySelectionTest` | 13 | 显示条目选择：固定/轮换/回退 |
| `RefreshTimingTest` | 9 | 换码跟随：周期边界对齐、不忙循环 |
| `IconHostTest` | 8 | 域名归一化（协议/端口/邮箱/IP） |

几条值得看的：

- **`RFC4226 官方测试向量 计数器 0 到 9`** — 用标准文档给的 10 个期望值验证 HOTP 实现
- **`前 12 次尝试累计等待超过 26 小时`** — 退避策略的真实成本
- **`穷举 100 万种组合的总耗时超过十年`** — 攻击面结论
- **`导出的链接能被自己重新解析回来`** — 保证迁移路径不会坏
- **`totp_manyDistinctSecrets_allMatchReference`** — 300 条不同密钥逐个对比参考实现
- **`等待时间始终为正，不会立即重复触发`** — 换码定时器不会退化成忙循环

### CI

`.github/workflows/build.yml`：每次推送到 `main` 自动跑 153 项测试 + 打 release 包 + 上传 APK 产物。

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

# 跑单元测试
./gradlew :app:testReleaseUnitTest

# 打 release 包
./gradlew :app:assembleRelease
```

产物：`android/app/build/outputs/apk/release/app-release.apk`

Windows 用 `gradlew.bat`。国内网络已在 `settings.gradle.kts` 配好阿里云镜像。

### 签名

`android/keystore/` 本地保存签名文件，**不入公开仓库**。缺失时退回本机 debug 签名（能构建，但签名会变）。

---

## 项目结构

```
KeyHub/
├── android/app/src/main/java/com/yg/keyhub/
│   ├── MainActivity.kt              单 Activity 宿主 + FLAG_SECURE
│   ├── KeyHubApp.kt                 根 Composable：主题、导航、弹层、开屏
│   ├── VaultViewModel.kt            全部状态与业务方法
│   │
│   ├── data/                        数据层
│   │   ├── VaultRepository.kt       加密读写、备份 v1/v2 兼容
│   │   ├── VaultSession.kt          进程级解锁会话（供磁贴/悬浮球读取）
│   │   ├── Totp.kt                  RFC 6238 TOTP + RFC 4226 HOTP + Steam
│   │   ├── OtpImporter.kt           otpauth / 裸 Base32 / 混合文本解析
│   │   ├── OtpMigration.kt          Google 迁移 protobuf
│   │   ├── WebDav.kt                WebDAV 客户端
│   │   ├── Platforms.kt             内置平台与别名表
│   │   └── TokenEntry.kt            条目数据模型
│   │
│   ├── security/                    安全层
│   │   ├── LockoutPolicy.kt         PIN 退避策略（纯函数，可直接测试）
│   │   ├── LockoutStore.kt          失败计数持久化
│   │   ├── VaultCrypto.kt           PBKDF2 + AES-GCM
│   │   └── BiometricVault.kt        AndroidKeyStore + 生物识别
│   │
│   ├── floatwin/                    悬浮球与通知栏
│   │   ├── FloatingCodeWindow.kt    悬浮球（品牌图标 / 拖拽 / 换码跟随 / 换令牌）
│   │   ├── FloatMenu.kt             悬浮层菜单（不用 Dialog，应用上下文弹不出）
│   │   ├── CodeNotificationService.kt  常驻通知前台服务
│   │   └── CopyCodeReceiver.kt      通知栏复制按钮
│   │
│   ├── widget/CodeWidgetProvider.kt 桌面小组件
│   ├── tile/TokenTileService.kt     快捷设置磁贴
│   ├── update/Updater.kt            多源版本检查 + 应用内更新
│   │
│   ├── util/                        工具
│   │   ├── OtpExporter.kt           otpauth 导出
│   │   ├── TimeDrift.kt             时钟偏差诊断
│   │   ├── SearchHighlight.kt       搜索高亮
│   │   ├── Base32.kt / PasswordGen.kt / QrDecoder.kt / IconStore.kt
│   │
│   └── ui/
│       ├── components/              TokenCard / SwipeReveal / PinPad / RingProgress / Motion
│       ├── screens/                 Splash / Lock / Home / Vault / Detail / Editor / Scan / Settings ...
│       └── theme/                   Color / Type / Theme / Tokens（设计令牌）
│
├── docs/                            版本清单、截图
├── tools/                           构建与图标脚本
└── .github/workflows/build.yml      CI
```

---

## 常见问题

**忘了 PIN 怎么办？**
数据是用 PIN 派生的密钥加密的，忘了就解不开，这是设计的必然代价。有备份的话：卸载重装 → 建新库 → 导入备份。

**验证码不对？**
三步排查：
1. 打开设置 → 「校验系统时间」，看手机时钟准不准（这是最常见原因）
2. 确认周期是 30 还是 60 秒
3. Steam 账号必须选 Steam 平台（5 位码）

**为什么有的平台抓不到已有密钥？**
各平台设计上就不允许事后读回。GitHub 只在首次设置时显示一次密钥，Google / Microsoft 只显示「已设置」。**拿到密钥的唯一时机是首次绑定的那一刻**。

**悬浮球不显示？**
需要在系统设置里给钥枢「显示在其他应用上层」权限。设置页点开关会自动跳到授权页，授权后回来再开一次。

**卸载会丢数据吗？**
会。卸载即删 App 私有目录。覆盖安装（同签名）不会。重要数据先配云备份或导出文件。

---

## 更新日志

### v2.1.3 — 悬浮球打磨

- **修复验证码不自动更新**：悬浮球改为对齐周期边界精确刷新（15/30/60 秒自适应），不再显示过期的码
- **修复只显示 3 位数字**：改为等实测宽度后再贴边定位，不再被屏幕右缘裁切
- **修复长按无菜单**：应用上下文弹不出 Dialog，改用 overlay window 实现
- **悬浮球显示品牌图标**：与列表一致（Google 四色 G / GitHub / Steam / 自定义 / 自传图）
- **长按可直接换令牌**：选完立即生效，图标和码一起变

### v2.1.0 — 四种取码方式

- **悬浮球**：码钉在屏幕边缘，点按复制，可拖拽，松手自动吸附侧边
- **通知栏常驻**：低优先级通知实时刷新，带「复制」按钮
- **桌面小组件**：不打开 App 就能看码
- **导出二维码**：换机 / 换工具扫一下
- **批量导出 otpauth**：Aegis / 2FAS / Bitwarden 都能导入
- **HOTP 支持**：RFC 4226 官方测试向量验证
- **时间漂移诊断**：验证码对不上时一键查时钟偏差
- **搜索命中高亮**：命中在备注里也能看见原因
- **显示条目可选**：自动 / 固定某一条 / 收藏间轮换

### v2.0.0 — 品牌与安全重构

- 新图标：中心钥匙孔 + 三道向心弧
- 开屏动画：标志弹入 → 光晕扩散 → 中英文名浮现
- **PIN 暴力破解防护**：五档退避阶梯 + 持久化计数
- **防截屏**：`FLAG_SECURE` 默认开启
- **快捷设置磁贴**：下拉通知栏一键取码
- 界面重构：焦点 + 静默结构，新增设计令牌层
- 左滑收藏：带阻尼与触感反馈
- 修复 Mac 缓存键碰撞导致验证码错误的问题

---

<div align="center">

**钥枢 KeyHub**

你的令牌，只在你手里

<sub>AES-256-GCM · PBKDF2 250 000 次 · 无后端 · 无统计 · 断网可用</sub>

</div>
