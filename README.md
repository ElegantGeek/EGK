# EGK — Elegant Geek Keep
> 面向 Android 开发者的纯通知驱动通用后台保活 SDK：普通 App 集成 AAR 即可零 Hook 保活；LSPosed 模块通过可选适配层把同一套内核注入目标 App 进程，由目标 App 自己的前台服务执行（不是 LSPosed 模块 APK 自己运行）。

## 功能

EGK 只有一套 SDK 内核与一套固定通知模板；普通 App 与 LSPosed 只是接入路径不同。

- **普通 App（AAR / 纯 SDK）**：引入 `egk-<版本>.aar`，在 `Application.onCreate` 初始化即可使用内置 `EgkKeepAliveService`，零 Hook。
- **LSPosed 模块**：引入核心 jar + `egk-xposed-<版本>.jar`；模块只负责把 Hook 安装进目标 App 进程，EGK 初始化、通知与保活都在目标 App 主进程内由目标 App 已有前台服务运行，**不是 LSPosed 模块 APK / 模块进程自己运行保活**。
- **固定通知模板**：标题 `<项目名> 服务`、正文 `后台保活运行中`、展开后唯一操作 `停止保活`；不提供自定义标题 / 正文 / 按钮 / 额外操作。普通 App 的 `.projectName(...)` 填自己的项目名；LSPosed 模式必须填**目标 App 的项目名/显示名**，不填模块自身名。
- **纯通知驱动保活**：前台服务常驻通知 + 屏幕感知通知补发 + 服务被清理后退避重启 + AlarmManager / JobScheduler / 开机看门狗 + ColorOS 优先的三步系统设置引导。
- **零音频 / 零 WakeLock / 零 WifiLock**：3.0 起彻底移除音频保活、WakeLock、WifiLock，避免持续占用音频通路与阻止 CPU 休眠，无 root / 无障碍依赖。
- **通用化核心**：`io.github.elegantgeek.egk`（Android Java 8 字节码，minSdk 26，零第三方依赖）；`io.github.elegantgeek.egk.xposed.EgkXposed` 仅编译期依赖 libxposed API 102。

## 技术栈 / 目录

- **技术栈**：Java 8 字节码、Android SDK（minSdk 26）；构建使用 JDK 17、`android-33` 的 `android.jar`、build-tools 36.0.0 D8；Xposed 适配层编译期依赖 libxposed API 102，不随核心库分发。
- `sdk/src/main/java/io/github/elegantgeek/egk/` — 保活核心、配置、通知、看门狗、ColorOS 引导；
- `sdk/src/xposed/java/io/github/elegantgeek/egk/xposed/` — LSPosed 生命周期与 WebView 适配；
- `sample/` — 纯 SDK、LSPosed 通用与 WPS 接入示例（仅示例，不参与 SDK 打包）；
- `tests/src/` — 纯 JVM 单测；
- `skill/egk/` — 仓库内独立维护的对接 Skill 子项目，不随 SDK 版本与 SDK 产物发布；
- `dist/` — 构建产物；`build.sh` — 一键构建、D8 校验、单测与打包。

### 构建产物

- `dist/egk-<版本>.aar` — 核心库 + Manifest（自动注册内置前台服务 / JobService / BootReceiver）+ consumer `proguard.txt`；
- `dist/egk-<版本>.jar` — 核心库（纯 SDK / 嵌入 App）；
- `dist/egk-xposed-<版本>.jar` — LSPosed / Xposed 生命周期适配层（装进模块 APK，注入目标 App 进程）；
- `dist/egk-source-<版本>.zip` — SDK 源码包（单根目录 `EGK/`，不含 `skill/`、`build/`、`dist/`、私有文件）；
- `EGK-v<版本>.zip` — SDK 完整工程包（源码 + 当前 `dist/`，不含 `skill/`、`build/`、私有文件）。

## 构建与运行

```bash
cd EGK
bash build.sh
```

流程：注入 `EgkBuildInfo` → 编译核心 / Xposed / AAR（内置 `proguard.txt`）→ 核心库与 Xposed 适配层 D8 校验 → 编译 sample → 运行 6 项 JVM 单测 → 打 SDK 源码包与完整工程包。

**验证边界**：编译、核心库与 Xposed 适配层 D8、sample 编译、6 项 JVM 单测（`EgkBackoffTest`、`EgkConfigTest`、`EgkLanAddressTest`、`EgkDiagnosticsTest`、`EgkServiceResolverTest`、`EgkPowerGuideTest`）通过；尚未在真机 / 模拟器实测，`EgkController` / `EgkWatchdog` / Xposed 生命周期的系统行为目前仅做静态审查，无设备级自动化测试。`specialUse` 前台服务类型在 Google Play 上架时需按要求申报；侧载 / 企业分发可直接使用。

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
```

系统设置引导示例：

```java
for (EgkPowerGuide.Step step : Egk.powerGuideSteps()) {
    // 展示 step.title / step.path / step.description
}
Egk.openPowerGuideStep(activity, EgkPowerGuide.STEP_BATTERY);    // 电池/后台行为
Egk.openPowerGuideStep(activity, EgkPowerGuide.STEP_AUTO_START); // 自启动（失败回落应用详情）
// STEP_RECENT_LOCK 无系统跳转入口，直接展示文字路径
```

完整示例见 `sample/EmbeddedSample.java`。

### LSPosed 模式

> **运行位置**：`egk-xposed` 只是装进 LSPosed 模块 APK 的适配层。模块负责把 Hook 安装到目标 App 进程，EGK 的初始化、通知和保活都**注入并在目标 App 主进程内运行**，由目标 App 已有的前台服务承担；**不是 LSPosed 模块 APK / 模块进程自己运行保活**。模块不能调用 `useBuiltInService()`，也不要在模块自己的 Service / 通知里做保活。
>
> **通知显示名**：LSPosed 模式的 `.projectName(...)` 填**目标 App 的项目名/显示名**，不填模块自身名。例如模块 `WPSNoteMcp` 注入目标 App `WPS笔记`，通知标题应显示 `WPS笔记 服务`。

```java
Egk.init(new EgkConfig.Builder()
        .autoServiceClass()          // 或显式 serviceClassName("com.app.MyFgsService")
        .projectName("WPS笔记")      // 目标 App 项目名（不是模块名）：WPS笔记 服务 / 后台保活运行中 / 停止保活
        .enabledController(hostPrefsController)
        .build());

EgkXposed.InstallResult r = EgkXposed.installUniversal(module, classLoader);
// 或 EgkXposed.install(module, classLoader, appClass, activityClass, serviceClass);
```

- `autoServiceClass()` 通过 `EgkServiceResolver` 读取宿主 Manifest：内置服务 > specialUse > dataSync > 其他 FGS > 普通 Service，并排除 `:remote` 等非主进程 Service 与看门狗 JobService。
- `EgkXposed` 负责 Hook `Application.attachBaseContext` / `Instrumentation.callActivityOnResume` / 服务 `onStartCommand`、`onDestroy`、`onTimeout` / WebView `onPause`、`pauseTimers`；模块作者不用自己写保活 Hook。
- 示例见 `sample/WpsNoteEgkSample.java`、`sample/UniversalEgkSample.java`。

### 保活机制（3.x）

1. **前台服务 + 固定模板常驻通知**：`EgkKeepAliveService` 或宿主已有 FGS；`START_STICKY`、`stopWithTask=false`、`exported=false`。内置服务默认声明 `specialUse|dataSync`，Android 14+ 自动用 `specialUse`（避免 Android 15+ dataSync 24 小时累计 6 小时超时），旧系统回落 Manifest 声明。
   - 通知标题 `<项目名> 服务`、正文 `后台保活运行中`、展开后唯一操作 `停止保活`；
   - 旧自定义通知 API 仅兼容保留，传入值会被忽略。
2. **屏幕感知通知监控**：亮屏每 2 秒（可配）用 `getActiveNotifications()` 检查，通知被划掉立即重发；熄屏暂停轮询、不持有 WakeLock，收到 `ACTION_SCREEN_ON` 立刻补查；通知总开关或通道关闭时按 `2s → 4s → … → 60s` 退避。
3. **服务被清理后重启**：`onDestroy` 时开关仍开启则按 `800ms → 1.6s → … → 60s`、最多 5 次重新拉起；显式 `stop()` / `ACTION_STOP` 置停止标记，不会被 `onDestroy` 自动复活。
4. **看门狗兜底**：AlarmManager 15 分钟心跳 + JobScheduler 持久周期任务（仅内置服务）+ `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` 恢复；`onTaskRemoved` 时重新布防。
5. **WebView 恢复辅助**：纯 SDK 由宿主在 WebView 暂停入口判断 `Egk.shouldBlockWebViewPause()` 或调用 `resumeTimers()` / `onResume()`；LSPosed 由 `EgkXposed` 默认拦截 `WebView.onPause()` / `pauseTimers()`（`Options().blockWebViewPause(false)` 可关）。
6. **ColorOS 优先的系统设置引导**：`EgkPowerGuide` 提供三步——完全允许后台行为、允许自启动、最近任务加锁。

### 配置项（EgkConfig.Builder）

| 方法 | 默认 | 说明 |
|---|---|---|
| `useBuiltInService()` / `serviceClassName()` / `autoServiceClass()` | 必填 | 服务来源 |
| `actionStart` / `actionStop` | `io.github.elegantgeek.egk.action.START/STOP` | 内部启停 action |
| `stopBroadcastAction` | `<包名>.action.EGK_STOP_FROM_NOTIFICATION` | 通知停止按钮广播 |
| `channelId` | `egk_service` | 通知通道 ID（通道名 / 描述固定为通知模板） |
| `projectName` | `EGK` | 项目名前缀，通知标题固定为 `<项目名> 服务`；普通 App 填自己的项目名，LSPosed 填目标 App 的项目名/显示名（不是模块名） |
| `notificationId` / `notificationColor` | `0x5750` / `#313333` | 通知 ID / 颜色 |
| `contentIntent` | 启动页 | 点击通知正文的跳转（不影响固定模板） |
| `notificationTitle` / `notificationActionLabel` / `contentProvider` / `channelName` / `channelDescription` | 已废弃 | 仅为兼容保留，传入值被忽略；标题 / 正文 / 按钮 / 通道名固定 |
| `enabledController` / `enabledCallback` | 内存开关(true) | 宿主开关读写与停止回调 |
| `log` | `EgkLog.DEFAULT` | 日志（tag `Egk`） |
| `notifyCheckIntervalMs` / `notifyBackoffMaxMs` | `2000` / `60000` | 通知检查周期 / 退避上限 |
| `destroyRestartMaxAttempts` | `5` | 销毁后最大自动重启次数 |
| `destroyRestartBaseDelayMs` / `destroyRestartMaxDelayMs` | `800` / `60000` | 销毁重启退避 |
| `watchdogEnabled` / `jobWatchdogEnabled` / `watchdogIntervalMs` | `true` / `true` / 15 分钟 | 看门狗 |
| `foregroundServiceType` | `FGS_TYPE_AUTO` | 显式 FGS 类型（`FGS_TYPE_SPECIAL_USE` / `FGS_TYPE_DATA_SYNC` / `FGS_TYPE_MANIFEST`） |

### API 速查（`io.github.elegantgeek.egk.Egk`）

`init` / `attachContext` / `setEnabled` / `onEnabledChanged` / `onForegroundActivity` / `start` / `stop` / `shutdown` / `refreshNotification` / `isEnabled` / `isRequested` / `isActive` / `isNotificationOurs` / `diagnostics` / `addListener` / `removeListener` / `shouldBlockWebViewPause` / `powerGuideSteps` / `openPowerGuideStep` / `areNotificationsEnabled` / `isIgnoringBatteryOptimizations` / `resolveServiceClassName` / `getHostContext` / `VERSION`。

`EgkDiagnostics` 字段：`version`、`enabled`、`requested`、`active`、`serviceBound`、`notificationOurs`、`notificationsEnabled`、`batteryOptimizationIgnored`、`backgroundRestricted`、`watchdogArmed`、`screenInteractive`。

### 使用注意

- `specialUse` 需要 Android 14+ 支持；旧系统自动退回两参 `startForeground`，不影响运行。
- ColorOS 上建议宿主把 `EgkPowerGuide` 三步展示给用户；系统白名单比任何代码保活都更稳定。
- 通知权限被关闭时不会无限重发，而是指数退避。
- 多进程宿主只在主进程 `init` / 安装 Hook。
- AAR 已内置 consumer `proguard.txt`；直接使用核心 jar 时请手动引用 `egk-consumer-rules.pro`。
- Android 12+ 的后台 FGS 启动限制无法仅靠 SDK 绕过：没有精确闹钟权限时 AlarmManager 只做非精确兜底，LSPosed 模式不会向目标 App 合并 JobService；系统白名单、自启动与前台恢复仍是关键。
- 本 SDK 只做后台保活，不处理宿主业务逻辑、网络协议或 UI。

## 版本与发布

- 当前版本：**3.2.0**（`versionCode=9`）
- 源码仓库：https://github.com/ElegantGeek/EGK （main）
- GitHub Releases：https://github.com/ElegantGeek/EGK/releases/tag/v3.2.0
- 本版 SDK 资产：
  - `egk-3.2.0.aar`
  - `egk-3.2.0.jar`
  - `egk-xposed-3.2.0.jar`
  - `egk-source-3.2.0.zip`
  - `EGK-v3.2.0.zip`
  - `EGK-CHANGELOG-v3.2.0.md`
  - `EGK-SHA256SUMS-v3.2.0.txt`

### 3.2.0 变更

- 保活通知改为固定模板：标题 `<项目名> 服务`、正文 `后台保活运行中`、展开后唯一操作 `停止保活`；新增 `EgkConfig.Builder.projectName(String)`，旧的自定义标题 / 正文 / 按钮 API 保留为兼容空操作并被忽略；
- 通知通道名称与描述同步固定，避免接入方自定义通知模板或把 URL 等动态内容写进保活通知；
- 明确 LSPosed 模式运行位置：`egk-xposed` 仅作为适配层注入目标 App 进程，保活由目标 App 进程内已有前台服务运行，不是 LSPosed 模块 APK 自己运行；
- 明确 LSPosed 模式 `projectName` 语义：必须填目标 App 的项目名/显示名（如 `WPS笔记`），不得填 LSPosed 模块自身名；
- 清理 SDK 源码中的特定应用引用，核心保持通用。

### 历史版本

- **3.1.3** / versionCode 8：版本对齐更新；历史 Release 见 https://github.com/ElegantGeek/EGK/releases/tag/v3.1.3
- **3.1.2** / versionCode 7：SDK 与 Skill 目录结构修正；历史 Release 见 https://github.com/ElegantGeek/EGK/releases/tag/v3.1.2
- **3.1.0** / versionCode 6：统一仓库基线；历史 Release 见 https://github.com/ElegantGeek/EGK/releases/tag/v3.1.0
- **3.0.2** / versionCode 5：修复 Xposed 接管宿主服务时 `onDestroy` / `onTimeout` 保留宿主原始实现；
- **3.0.1** / versionCode 4：修复启停竞态、Xposed 服务 Hook 误命中、退避溢出、通知重发与看门狗取消；移除旧媒体保活残留；
- **3.0.0** / versionCode 3：彻底移除音频保活、WakeLock、WifiLock；新增屏幕感知通知监控、`EgkPowerGuide` 与诊断字段；
- 更早版本见 GitHub Releases 历史记录。