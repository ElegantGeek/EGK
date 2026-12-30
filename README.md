# EGK — Elegant Geek Keep
> 面向 Android 开发者的纯通知驱动通用后台保活 SDK：普通 App 集成 AAR 即可保活，嵌入宿主应用本身，以宿主包名/进程运行，只提供纯 SDK 接入。

## 功能

- **纯 SDK**：引入 `egk-<版本>.aar`，在 `Application.onCreate` 初始化即可使用内置 `EgkKeepAliveService`；SDK 随宿主 App 运行，保活宿主 App 本身。
- **固定通知模板**：标题 `<项目名> 服务`、正文 `后台保活运行中`、展开后唯一操作 `停止保活`；不提供自定义标题 / 正文 / 按钮 / 额外操作。`.projectName(...)` 填宿主自己的项目名。
- **纯通知驱动保活**：前台服务常驻通知 + 屏幕感知通知补发 + 服务被清理后退避重启 + AlarmManager / JobScheduler / 开机看门狗 + 全系统三步通用系统设置引导（直接申请忽略电池优化；自启动优先系统页、失败回落应用详情）。
- **零音频 / 零 WakeLock / 零 WifiLock**：不使用音频保活、WakeLock、WifiLock，避免持续占用音频通路与阻止 CPU 休眠，无 root / 无障碍依赖。
- **通用化核心**：`io.github.elegantgeek.egk`（Android Java 8 字节码，minSdk 26，零第三方依赖）。
- **可选 EGK WebView 子项目**：纯 SDK WebView 暂停辅助，独立维护、独立发布。

## 技术栈 / 目录

- **技术栈**：Java 8 字节码、Android SDK（minSdk 26）；构建使用 JDK 17、`android-33` 的 `android.jar`、build-tools 36.0.0 D8；零第三方依赖。
- `sdk/src/main/java/io/github/elegantgeek/egk/` — 保活核心、配置、通知、看门狗、全系统系统设置引导；
- `sample/` — 纯 SDK 接入示例（仅示例，不参与 SDK 打包）；
- `tests/src/` — 纯 JVM 单测；
- `skill/egk/` — 仓库内独立维护的对接 Skill 子项目，独立版本；含 `SKILL.md` 与伴随 CLI `egk`（`check-src` / `build` / `audit`）；每次 SDK GitHub Release 附带当前 Skill 文件 `egk-skill-<skill版本>.md` 供查看（不写入 SDK 产物与完整工程包）；
- `egk-webview/` — 可选独立子项目 **EGK WebView**（纯 SDK WebView 辅助，独立构建与发版，不参与根构建与完整包）；
- `dist/` — 构建产物；`build.sh` — 一键构建、D8 校验、单测与打包。

相关可选子项目见 [`egk-webview/`](egk-webview/README.md)（EGK WebView，独立维护，不随 EGK 发布，EGK 主体不引用、不依赖它）。

### 构建产物

- `dist/egk-<版本>.aar` — 核心库 + Manifest（自动注册内置前台服务 / JobService / BootReceiver）+ consumer `proguard.txt`；
- `dist/egk-<版本>.jar` — 核心库（纯 SDK / 嵌入 App）；
- `egk-v<版本>.zip` — SDK 完整工程包（单根目录 `EGK/`，包含 README、CHANGELOG、SDK 源码 + 当前 `dist/` 产物，不含 `skill/`、`egk-webview/`、`build/`、私有文件）；
- `egk-skill-<skill版本>.md` — 当前对接 Skill 文件（独立版本，随 SDK Release 附带供查看，不写入完整工程包）。

## 构建与运行

```bash
cd EGK
bash build.sh
```

流程：注入 `EgkBuildInfo` → 编译核心 / AAR（内置 `proguard.txt`）→ 核心库 D8 校验 → 编译 sample → 运行 5 项 JVM 单测 → 打 SDK 完整工程包（含源码与 `dist/`）。

### 伴随 CLI（Skill 配套）

`skill/egk/egk` 是随 Skill 分发的零依赖 Python 3 CLI（安装后命令名 `egk`）：

```bash
egk check-src <EGK仓库根> [--webview]   # 校验 5.0.3/15、纯 SDK 产物与 WebView 2.0.3 基线
egk build <EGK仓库根> [--webview]       # 运行 build.sh 并重新校验产物
egk audit <目标App工程根>                # 静态审计纯 SDK 接入与红线残留
```

退出码：`0` 通过（`audit` 可含 WARN）、`1` 有 FAIL、`2` 用法/IO 错误。CLI 只做机械校验，`SYS` 系统白名单、Gradle 构建与真机验证仍由 Skill 流程保证。

**验证边界**：编译、核心库 D8、sample 编译、5 项 JVM 单测（`EgkBackoffTest`、`EgkConfigTest`、`EgkDiagnosticsTest`、`EgkServiceResolverTest`、`EgkPowerGuideTest`）通过；尚未在真机 / 模拟器实测，`EgkController` / `EgkWatchdog` 的系统行为目前仅做静态审查，无设备级自动化测试。`specialUse` 前台服务类型在 Google Play 上架时需按要求申报；侧载 / 企业分发可直接使用。

## 使用

### 纯 SDK 快速接入

```java
// Application.onCreate()
Egk.init(app, new EgkConfig.Builder()
        .useBuiltInService()                 // 内置 EgkKeepAliveService
        .projectName("MyApp")                // 普通 App 填自己的项目名：MyApp 服务 / 后台保活运行中 / 停止保活
        .enabledController(new EgkConfig.InMemoryEnabledController(false))
        .enabledCallback(enabled -> { /* 同步宿主业务状态 */ })
        .build());

// Activity.onResume()
Egk.onForegroundActivity(this, Egk.isEnabled());

// 开关变化
Egk.setEnabled(true);
```

宿主 Manifest 权限（AAR 已自动合并；仅用 jar 时手动声明）：

```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" /> <!-- Android 13+ 运行时申请 -->
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
<uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" /> <!-- 直接申请忽略电池优化 -->
```

系统设置引导示例：

```java
for (EgkPowerGuide.Step step : Egk.powerGuideSteps()) {
    // 展示 step.title / step.path / step.description
}
Egk.openPowerGuideStep(activity, EgkPowerGuide.STEP_BATTERY);    // 直接申请忽略电池优化（系统授权弹窗）
Egk.openPowerGuideStep(activity, EgkPowerGuide.STEP_AUTO_START); // 优先系统自启动页，失败回落应用详情
// STEP_RECENT_LOCK 无系统跳转入口，直接展示文字路径
```

> **所有系统都必须先完成这三步再验证保活**：允许后台运行 / 关闭省电优化（电池优化设为不优化）、允许自启动、最近任务加锁。未走完系统白名单配置前，后台被冻结或请求超时不能判定为 EGK 失效。

完整示例见 `sample/EmbeddedSample.java`。

### 保活机制

1. **前台服务 + 固定模板常驻通知**：`EgkKeepAliveService`；`START_STICKY`、`stopWithTask=false`、`exported=false`。默认声明 `specialUse|dataSync`，Android 14+ 自动用 `specialUse`（避免 Android 15+ dataSync 24 小时累计 6 小时超时），旧系统回落 Manifest 声明。
   - 通知标题 `<项目名> 服务`、正文 `后台保活运行中`、展开后唯一操作 `停止保活`。
2. **屏幕感知通知监控**：亮屏每 2 秒（可配）用 `getActiveNotifications()` 检查，通知被划掉立即重发；熄屏暂停轮询、不持有 WakeLock，收到 `ACTION_SCREEN_ON` 立刻补查；通知总开关或通道关闭时按 `2s → 4s → … → 60s` 退避。
3. **服务被清理后重启**：`onDestroy` 时开关仍开启则按 `800ms → 1.6s → … → 60s`、最多 5 次重新拉起；显式 `stop()` / `ACTION_STOP` 置停止标记，不会被 `onDestroy` 自动复活。
4. **看门狗兜底**：AlarmManager 15 分钟心跳 + JobScheduler 持久周期任务（仅内置服务）+ `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` 恢复；`onTaskRemoved` 时重新布防。
5. **全系统通用系统设置引导**：`EgkPowerGuide` 提供三步——允许后台运行（直接申请忽略电池优化）、允许自启动（优先系统自启动管理页，失败回落应用详情）、最近任务加锁；引导文案不含厂商专属路径，配置前置要求见上节。

### 配置项（EgkConfig.Builder）

| 方法 | 默认 | 说明 |
|---|---|---|
| `useBuiltInService()` | 必填 | 使用内置 `EgkKeepAliveService`（纯 SDK 标准用法） |
| `serviceClassName()` | — | 高级用法：自定义宿主已有前台服务类名（一般无需使用） |
| `actionStart` / `actionStop` | `io.github.elegantgeek.egk.action.START/STOP` | 内部启停 action |
| `stopBroadcastAction` | `<包名>.action.EGK_STOP_FROM_NOTIFICATION` | 通知停止按钮广播 |
| `channelId` | `egk_service` | 通知通道 ID（通道名 / 描述固定为通知模板） |
| `projectName` | `EGK` | 项目名前缀，通知标题固定为 `<项目名> 服务`；普通 App 填自己的项目名 |
| `notificationId` / `notificationColor` | `0x5750` / `#313333` | 通知 ID / 颜色 |
| `contentIntent` | 启动页 | 点击通知正文的跳转（不影响固定模板） |
| `enabledController` / `enabledCallback` | 内存开关(true) | 宿主开关读写与停止回调 |
| `log` | `EgkLog.DEFAULT` | 日志（tag `Egk`） |
| `notifyCheckIntervalMs` / `notifyBackoffMaxMs` | `2000` / `60000` | 通知检查周期 / 退避上限 |
| `destroyRestartMaxAttempts` | `5` | 销毁后最大自动重启次数 |
| `destroyRestartBaseDelayMs` / `destroyRestartMaxDelayMs` | `800` / `60000` | 销毁重启退避 |
| `watchdogEnabled` / `jobWatchdogEnabled` / `watchdogIntervalMs` | `true` / `true` / 15 分钟 | 看门狗 |
| `foregroundServiceType` | `FGS_TYPE_AUTO` | 显式 FGS 类型（`FGS_TYPE_SPECIAL_USE` / `FGS_TYPE_DATA_SYNC` / `FGS_TYPE_MANIFEST`） |

### API 速查（`io.github.elegantgeek.egk.Egk`）

`init` / `setEnabled` / `onEnabledChanged` / `onForegroundActivity` / `start` / `stop` / `shutdown` / `refreshNotification` / `isEnabled` / `isRequested` / `isActive` / `isNotificationOurs` / `diagnostics` / `addListener` / `removeListener` / `powerGuideSteps` / `openPowerGuideStep` / `areNotificationsEnabled` / `isIgnoringBatteryOptimizations` / `getHostContext` / `VERSION`。

`EgkDiagnostics` 字段：`version`、`enabled`、`requested`、`active`、`serviceBound`、`notificationOurs`、`notificationsEnabled`、`batteryOptimizationIgnored`、`backgroundRestricted`、`watchdogArmed`、`screenInteractive`。

### 使用注意

- `specialUse` 需要 Android 14+ 支持；旧系统自动退回两参 `startForeground`，不影响运行。
- 通知权限被关闭时不会无限重发，而是指数退避。
- 多进程宿主只在主进程 `init`。
- AAR 已内置 consumer `proguard.txt`；直接使用核心 jar 时请手动引用 `egk-consumer-rules.pro`。
- Android 12+ 的后台 FGS 启动限制无法仅靠 SDK 绕过：没有精确闹钟权限时 AlarmManager 只做非精确兜底；系统白名单、自启动与前台恢复仍是关键。
- 直接申请忽略电池优化使用 Android 标准 `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`，需声明 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`；Google Play 上架对该权限有政策限制，侧载 / 企业分发可直接使用。
- 本 SDK 只做后台保活，不处理宿主业务逻辑或 UI。

## 版本与发布

- 当前版本：**5.0.3**（`versionCode=15`）
- 源码仓库：https://github.com/ElegantGeek/EGK （main）
- GitHub Releases：https://github.com/ElegantGeek/EGK/releases/tag/v5.0.3
- 本版 SDK 资产：
  - `egk-5.0.3.aar`
  - `egk-5.0.3.jar`
  - `egk-v5.0.3.zip`
  - `egk-changelog-v5.0.3.md`
  - `egk-sha256sums-v5.0.3.txt`
  - `egk-skill-5.1.3.md`
- egk Skill / CLI Release：https://github.com/ElegantGeek/EGK/releases/tag/egk-skill-v5.1.3
- 历史变更见 [`CHANGELOG.md`](CHANGELOG.md)。
