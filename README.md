# EGK — Elegant Geek Keep
> 面向 Android 开发者的纯通知驱动通用后台保活 SDK：普通 App 集成 AAR 即可零 Hook 保活；LSPosed 模块通过可选适配层把同一套内核注入目标 App 进程，由目标 App 自己的前台服务执行（不是 LSPosed 模块 APK 自己运行）。

## 功能

EGK 只有一套 SDK 内核与一套固定通知模板；普通 App 与 LSPosed 只是接入路径不同。

- **普通 App（AAR / 纯 SDK）**：引入 `egk-<版本>.aar`，在 `Application.onCreate` 初始化即可使用内置 `EgkKeepAliveService`，零 Hook。
- **LSPosed 模块**：引入核心 jar + `egk-xposed-<版本>.jar`；模块只负责把 Hook 安装进目标 App 进程，EGK 初始化、通知与保活都在目标 App 主进程内由目标 App 已有前台服务运行，**不是 LSPosed 模块 APK / 模块进程自己运行保活**。
- **固定通知模板**：标题 `<项目名> 服务`、正文 `后台保活运行中`、展开后唯一操作 `停止保活`；不提供自定义标题 / 正文 / 按钮 / 额外操作。普通 App 的 `.projectName(...)` 填自己的项目名；LSPosed 模式必须填**目标 App 的项目名/显示名**，不填模块自身名。
- **纯通知驱动保活**：前台服务常驻通知 + 屏幕感知通知补发 + 服务被清理后退避重启 + AlarmManager / JobScheduler / 开机看门狗 + 全系统三步系统设置引导（ColorOS 优先跳转）。
- **全系统配置前置**：无论 ColorOS、MIUI/HyperOS、OriginOS、One UI 或其他 Android 系统，接入后都必须先按 `EgkPowerGuide` 完成系统白名单配置，再验证保活；未完成前出现后台冻结或请求超时不能判定为 EGK 失效。
- **零音频 / 零 WakeLock / 零 WifiLock**：3.0 起彻底移除音频保活、WakeLock、WifiLock，避免持续占用音频通路与阻止 CPU 休眠，无 root / 无障碍依赖。
- **通用化核心**：`io.github.elegantgeek.egk`（Android Java 8 字节码，minSdk 26，零第三方依赖）；`io.github.elegantgeek.egk.xposed.EgkXposed` 仅编译期依赖 libxposed API 102。

## 技术栈 / 目录

- **技术栈**：Java 8 字节码、Android SDK（minSdk 26）；构建使用 JDK 17、`android-33` 的 `android.jar`、build-tools 36.0.0 D8；Xposed 适配层编译期依赖 libxposed API 102，不随核心库分发。
- `sdk/src/main/java/io/github/elegantgeek/egk/` — 保活核心、配置、通知、看门狗、全系统系统设置引导；
- `sdk/src/xposed/java/io/github/elegantgeek/egk/xposed/` — LSPosed 生命周期适配；
- `sample/` — 纯 SDK 与 LSPosed 通用接入示例（仅示例，不参与 SDK 打包）；
- `tests/src/` — 纯 JVM 单测；
- `skill/egk/` — 仓库内独立维护的对接 Skill 子项目，独立版本；每次 SDK GitHub Release 附带当前 Skill 文件 `egk-skill-<skill版本>.md` 供查看（不写入 SDK 产物与完整工程包）；
- `egk-webview/` — 可选独立子项目 **EGK WebView**（WebView 防冻结扩展，独立构建与发版，不参与根构建与完整包）；
- `dist/` — 构建产物；`build.sh` — 一键构建、D8 校验、单测与打包。

相关可选子项目见 [`egk-webview/`](egk-webview/README.md)（EGK WebView，独立维护，不随 EGK 发布，EGK 主体不引用、不依赖它）。

### 构建产物

- `dist/egk-<版本>.aar` — 核心库 + Manifest（自动注册内置前台服务 / JobService / BootReceiver）+ consumer `proguard.txt`；
- `dist/egk-<版本>.jar` — 核心库（纯 SDK / 嵌入 App）；
- `dist/egk-xposed-<版本>.jar` — LSPosed / Xposed 生命周期适配层（装进模块 APK，注入目标 App 进程）；
- `egk-v<版本>.zip` — SDK 完整工程包（单根目录 `EGK/`，包含 SDK 源码 + 当前 `dist/` 产物，不含 `skill/`、`build/`、私有文件）；
- `egk-skill-<skill版本>.md` — 当前对接 Skill 文件（独立版本，随 SDK Release 附带供查看，不写入完整工程包）。

## 构建与运行

```bash
cd EGK
bash build.sh
```

流程：注入 `EgkBuildInfo` → 编译核心 / Xposed / AAR（内置 `proguard.txt`）→ 核心库与 Xposed 适配层 D8 校验 → 编译 sample → 运行 5 项 JVM 单测 → 打 SDK 完整工程包（含源码与 `dist/`）。

**验证边界**：编译、核心库与 Xposed 适配层 D8、sample 编译、5 项 JVM 单测（`EgkBackoffTest`、`EgkConfigTest`、`EgkDiagnosticsTest`、`EgkServiceResolverTest`、`EgkPowerGuideTest`）通过；尚未在真机 / 模拟器实测，`EgkController` / `EgkWatchdog` / Xposed 生命周期的系统行为目前仅做静态审查，无设备级自动化测试。`specialUse` 前台服务类型在 Google Play 上架时需按要求申报；侧载 / 企业分发可直接使用。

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

> **所有系统都必须先完成这三步再验证保活**：允许后台运行 / 关闭省电优化（电池优化设为不优化）、允许自启动、最近任务加锁；ColorOS 还要检查应用速冻 / 睡眠待机限制。未走完系统白名单配置前，后台被冻结或请求超时不能判定为 EGK 失效。

完整示例见 `sample/EmbeddedSample.java`。

### LSPosed 模式

> **运行位置**：`egk-xposed` 只是装进 LSPosed 模块 APK 的适配层。模块负责把 Hook 安装到目标 App 进程，EGK 的初始化、通知和保活都**注入并在目标 App 主进程内运行**，由目标 App 已有的前台服务承担；**不是 LSPosed 模块 APK / 模块进程自己运行保活**。模块不能调用 `useBuiltInService()`，也不要在模块自己的 Service / 通知里做保活。
>
> **通知显示名**：LSPosed 模式的 `.projectName(...)` 填**目标 App 的项目名/显示名**，不填模块自身名。例如模块 `DemoModule` 注入目标 App `TargetApp`，通知标题应显示 `TargetApp 服务`。

```java
Egk.init(new EgkConfig.Builder()
        .autoServiceClass()          // 或显式 serviceClassName("com.app.MyFgsService")
        .projectName("TargetApp")    // 目标 App 项目名（不是模块名）：TargetApp 服务 / 后台保活运行中 / 停止保活
        .enabledController(hostPrefsController)
        .build());

EgkXposed.InstallResult r = EgkXposed.installUniversal(module, classLoader);
// 或 EgkXposed.install(module, classLoader, appClass, activityClass, serviceClass);
```

- `autoServiceClass()` 通过 `EgkServiceResolver` 读取宿主 Manifest：内置服务 > specialUse > dataSync > 其他 FGS > 普通 Service，并排除 `:remote` 等非主进程 Service 与看门狗 JobService。
- `EgkXposed` 负责 Hook `Application.attachBaseContext` / `Instrumentation.callActivityOnResume` / 服务 `onStartCommand`、`onDestroy`、`onTimeout`；模块作者不用自己写保活 Hook。
- **系统白名单前置**：LSPosed 模式与普通 App 一样，也必须先让用户按 `EgkPowerGuide` 完成目标 App 的三步系统设置（所有系统，不只 ColorOS）；模块应在管理页或说明中展示这三步并确认配置后再验证保活。
- 示例见 `sample/EmbeddedSample.java`、`sample/UniversalEgkSample.java`。

### 保活机制

1. **前台服务 + 固定模板常驻通知**：`EgkKeepAliveService` 或宿主已有 FGS；`START_STICKY`、`stopWithTask=false`、`exported=false`。内置服务默认声明 `specialUse|dataSync`，Android 14+ 自动用 `specialUse`（避免 Android 15+ dataSync 24 小时累计 6 小时超时），旧系统回落 Manifest 声明。
   - 通知标题 `<项目名> 服务`、正文 `后台保活运行中`、展开后唯一操作 `停止保活`；
   - 旧自定义通知 API 仅兼容保留，传入值会被忽略。
2. **屏幕感知通知监控**：亮屏每 2 秒（可配）用 `getActiveNotifications()` 检查，通知被划掉立即重发；熄屏暂停轮询、不持有 WakeLock，收到 `ACTION_SCREEN_ON` 立刻补查；通知总开关或通道关闭时按 `2s → 4s → … → 60s` 退避。
3. **服务被清理后重启**：`onDestroy` 时开关仍开启则按 `800ms → 1.6s → … → 60s`、最多 5 次重新拉起；显式 `stop()` / `ACTION_STOP` 置停止标记，不会被 `onDestroy` 自动复活。
4. **看门狗兜底**：AlarmManager 15 分钟心跳 + JobScheduler 持久周期任务（仅内置服务）+ `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` 恢复；`onTaskRemoved` 时重新布防。
5. **全系统系统设置引导（ColorOS 优先跳转）**：`EgkPowerGuide` 提供三步——允许后台运行 / 关闭省电优化、允许自启动、最近任务加锁；所有系统接入后都必须先完成这三步再验证保活。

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

`init` / `attachContext` / `setEnabled` / `onEnabledChanged` / `onForegroundActivity` / `start` / `stop` / `shutdown` / `refreshNotification` / `isEnabled` / `isRequested` / `isActive` / `isNotificationOurs` / `diagnostics` / `addListener` / `removeListener` / `powerGuideSteps` / `openPowerGuideStep` / `areNotificationsEnabled` / `isIgnoringBatteryOptimizations` / `resolveServiceClassName` / `getHostContext` / `VERSION`。

`EgkDiagnostics` 字段：`version`、`enabled`、`requested`、`active`、`serviceBound`、`notificationOurs`、`notificationsEnabled`、`batteryOptimizationIgnored`、`backgroundRestricted`、`watchdogArmed`、`screenInteractive`。

### 使用注意

- `specialUse` 需要 Android 14+ 支持；旧系统自动退回两参 `startForeground`，不影响运行。
- **所有系统**接入后都必须先让用户完成 `EgkPowerGuide` 三步系统白名单（允许后台运行、允许自启动、最近任务锁定）；未完成前出现后台被冻结或请求超时不能判定 EGK 失效。系统白名单比任何代码保活都更稳定。
- 通知权限被关闭时不会无限重发，而是指数退避。
- 多进程宿主只在主进程 `init` / 安装 Hook。
- AAR 已内置 consumer `proguard.txt`；直接使用核心 jar 时请手动引用 `egk-consumer-rules.pro`。
- Android 12+ 的后台 FGS 启动限制无法仅靠 SDK 绕过：没有精确闹钟权限时 AlarmManager 只做非精确兜底，LSPosed 模式不会向目标 App 合并 JobService；系统白名单、自启动与前台恢复仍是关键。
- 本 SDK 只做后台保活，不处理宿主业务逻辑、网络协议或 UI。

## 版本与发布

- 当前版本：**4.0.1**（`versionCode=11`）
- 源码仓库：https://github.com/ElegantGeek/EGK （main）
- GitHub Releases：https://github.com/ElegantGeek/EGK/releases/tag/v4.0.1
- 本版 SDK 资产：
  - `egk-4.0.1.aar`
  - `egk-4.0.1.jar`
  - `egk-xposed-4.0.1.jar`
  - `egk-v4.0.1.zip`
  - `egk-changelog-v4.0.1.md`
  - `egk-sha256sums-v4.0.1.txt`

### 4.0.1 变更

- `EgkPowerGuide` 改为全系统通用表述，三步引导适用于所有 Android 系统；ColorOS 仍优先跳转，其他系统回落应用详情与通用文字路径；
- 文档明确系统白名单配置是所有系统、所有接入模式的保活验证前置，必须先完成再测试/判定失败；
- 无 API 或保活行为破坏性变更。

### 4.0.0 变更（破坏性）

- 主体收窄为通用保活：移除 `Egk.shouldBlockWebViewPause()`、`EgkXposed` 中的 WebView Hook、`Options` 以及带 `Options` 的安装重载；WebView 防冻结能力拆为独立子项目 **EGK WebView**（`egk-webview/`，版本 1.0.0），EGK 主体不引用、不依赖、不随包发布；
- 移除与保活无关的局域网地址工具 `EgkLanAddress` 及其单测（JVM 单测 6 项→5 项）；移除特定应用示例 `WpsNoteEgkSample` 及文档中的特定应用残留，仅保留通用示例 `EmbeddedSample`、`UniversalEgkSample`；
- 固定通知模板、配置项与保活行为不变。

### 历史版本

- **3.2.0** / versionCode 9：保活通知改为固定模板（`<项目名> 服务` / `后台保活运行中` / `停止保活`），明确 LSPosed 运行位置与 `projectName` 语义；历史 Release 见 https://github.com/ElegantGeek/EGK/releases/tag/v3.2.0
- **3.1.3** / versionCode 8：版本对齐更新；历史 Release 见 https://github.com/ElegantGeek/EGK/releases/tag/v3.1.3
- **3.1.2** / versionCode 7：SDK 与 Skill 目录结构修正；历史 Release 见 https://github.com/ElegantGeek/EGK/releases/tag/v3.1.2
- **3.1.0** / versionCode 6：统一仓库基线；历史 Release 见 https://github.com/ElegantGeek/EGK/releases/tag/v3.1.0
- **3.0.2** / versionCode 5：修复 Xposed 接管宿主服务时 `onDestroy` / `onTimeout` 保留宿主原始实现；
- **3.0.1** / versionCode 4：修复启停竞态、Xposed 服务 Hook 误命中、退避溢出、通知重发与看门狗取消；移除旧媒体保活残留；
- **3.0.0** / versionCode 3：彻底移除音频保活、WakeLock、WifiLock；新增屏幕感知通知监控、`EgkPowerGuide` 与诊断字段；
- 更早版本见 GitHub Releases 历史记录。