# EGK — Elegant Geek Keep
> 面向 Android 开发者的纯通知驱动通用后台保活 SDK：普通 App 集成 AAR 即可零 Hook 保活，LSPosed 模块可通过可选适配层复用同一套内核。

## 功能

**EGK 3.1.3** 支持两种接入方式：普通 App 集成 AAR 即可零 Hook 保活；LSPosed 模块（libxposed API 102）也可以通过 `egk-xposed` 适配层直接复用同一套内核。

3.0 起彻底移除音频保活、WakeLock、WifiLock，避免持续占用音频通路与阻止 CPU 休眠；默认只保留「前台服务常驻通知 + 屏幕感知通知补发 + 清理后重启 + 看门狗」。

- 核心库：`io.github.elegantgeek.egk`（Android Java 8 字节码，minSdk 26，零第三方依赖）
- Xposed 适配层（可选）：`io.github.elegantgeek.egk.xposed.EgkXposed`（libxposed API 102，仅编译期依赖）
- 产物：
  - `skill/egk/SKILL.md` — 对接开发 Skill（EGK V3.1.3，给独立管理对话或模块开发者使用）
  - `dist/egk-3.1.3.aar` — 核心库 + Manifest（自动注册内置前台服务 / JobService / BootReceiver）+ consumer `proguard.txt`
  - `dist/egk-3.1.3.jar` — 核心库（纯 SDK / 嵌入 App）
  - `dist/egk-xposed-3.1.3.jar` — LSPosed / Xposed 生命周期适配层
  - `dist/egk-source-3.1.3.zip` — 核心源码包
  - `EGK-v3.1.3.zip` — 完整工程包（含 dist，排除 `build/`）

## 保活机制（3.0）

1. **前台服务 + 常驻通知**：`EgkKeepAliveService` 或宿主已有 FGS；`START_STICKY`、`stopWithTask=false`、`exported=false`。内置服务默认声明 `specialUse|dataSync`，Android 14+ 自动用 `specialUse`（避免 Android 15+ dataSync 24 小时累计 6 小时超时），旧系统回落 Manifest 声明。
2. **屏幕感知通知监控**：
   - 屏幕亮着时每 2 秒（可配）用 `getActiveNotifications()` 检查，通知被划掉立即通过 `startForeground()` 或 `notify()` 重发；
   - 屏幕熄灭时暂停轮询，不持有 WakeLock，CPU 可正常休眠；
   - 收到 `ACTION_SCREEN_ON` 立刻补查一次；
   - 通知总开关或通道被关闭时按 `2s → 4s → … → 60s` 退避，不无限重发。
3. **服务被清理后重启**：`onDestroy` 时开关仍开启则按 `800ms → 1.6s → … → 60s`、最多 5 次重新拉起；显式 `stop()` / `ACTION_STOP` 会置停止标记，不会被 onDestroy 自动复活。
4. **看门狗兜底**：AlarmManager 15 分钟心跳（`PendingIntent.getForegroundService`）+ JobScheduler 持久周期任务（仅内置服务）+ `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` 恢复；`onTaskRemoved` 时重新布防。
5. **WebView 恢复辅助**：
   - 纯 SDK：宿主在 WebView 暂停入口判断 `Egk.shouldBlockWebViewPause()`，或每次调用前执行 `webView.resumeTimers()` + `webView.onResume()`；
   - LSPosed：`EgkXposed` 默认拦截 `WebView.onPause()` / `pauseTimers()`（`Options().blockWebViewPause(false)` 可关），保活开启时阻止 JS 定时器冻结。
6. **ColorOS 优先的系统设置引导**：`EgkPowerGuide` / `Egk.powerGuideSteps()` 提供三步：
   - 允许后台运行 / 关闭省电优化（ColorOS 合并为「完全允许后台行为」）
   - 允许自启动
   - 最近任务加锁

## 使用

### 纯 SDK 快速接入

```java
// Application.onCreate()
Egk.init(app, new EgkConfig.Builder()
        .useBuiltInService()                 // 内置 EgkKeepAliveService
        .notificationTitle("后台服务")
        .notificationActionLabel("停止服务")
        .contentProvider(ctx -> "后台服务运行中")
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

```java
Egk.init(new EgkConfig.Builder()
        .autoServiceClass()          // 或显式 serviceClassName("com.app.MyFgsService")
        .enabledController(hostPrefsController)
        .build());

EgkXposed.InstallResult r = EgkXposed.installUniversal(module, classLoader);
// 或 EgkXposed.install(module, classLoader, appClass, activityClass, serviceClass);
```

- `autoServiceClass()` 通过 `EgkServiceResolver` 读取宿主 Manifest：内置服务 > specialUse > dataSync > 其他 FGS > 普通 Service，并排除 `:remote` 等非主进程 Service 与看门狗 JobService。
- `EgkXposed` 负责 Hook `Application.attachBaseContext` / `Instrumentation.callActivityOnResume` / 服务 `onStartCommand`、`onDestroy`、`onTimeout` / WebView `onPause`、`pauseTimers`；模块作者不用自己写保活 Hook。
- 示例见 `sample/WpsNoteEgkSample.java`、`sample/UniversalEgkSample.java`。

### 对接 Skill（`skill/egk/SKILL.md`）

`skill/egk/SKILL.md`（EGK V3.1.3）是给独立管理对话或模块开发者使用的对接开发手册，覆盖纯 SDK、LSPosed 与混合三模式、权限、构建验证和红线；直接让管理对话读取它即可，不需要改 SDK 核心。

### 配置项（EgkConfig.Builder）

| 方法 | 默认 | 说明 |
|---|---|---|
| `useBuiltInService()` / `serviceClassName()` / `autoServiceClass()` | 必填 | 服务来源 |
| `actionStart` / `actionStop` | `io.github.elegantgeek.egk.action.START/STOP` | 内部启停 action |
| `stopBroadcastAction` | `<包名>.action.EGK_STOP_FROM_NOTIFICATION` | 通知停止按钮广播 |
| `channelId` / `channelName` / `channelDescription` | `egk_service` / `后台服务` / `后台服务保活通知` | 通知通道 |
| `notificationId` / `notificationTitle` / `notificationActionLabel` / `notificationColor` | `0x5750` / `后台服务` / `停止服务` / `#313333` | 通知 |
| `contentProvider` / `contentIntent` | 空串 / 启动页 | 通知正文与点击 |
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

## 3.1.3 变更

- 对接 Skill `egk` V3.1.2 → V3.1.3：`SRC` 键补充公开仓库与 Release 地址（https://github.com/ElegantGeek/EGK ），未指定仓库时仍先问、不自行猜测；
- 统一版本对齐：SDK 升至 `3.1.3` / `versionCode=8`（相对 3.1.2 仅版本号变化，功能与 API 不变），与 `skill/egk/SKILL.md` 的 V3.1.3 一致；
- SDK 产物、源码包、对接 Skill 与校验文件随 GitHub Release `v3.1.3` 同一批发布。

## 3.1.2 变更

- 统一版本对齐：SDK 升至 `3.1.2` / `versionCode=7`（相对 3.1.0 仅版本号变化，功能与 API 不变），与 `skill/egk/SKILL.md` 的 V3.1.2 一致；
- 对接 Skill 板块按 EGS V3.7.0 修正：目录改为 `skill/egk/SKILL.md`（目录名与 `name: egk` 一致）；SDK 基线事实同步至 3.1.2 / `versionCode=7`，Skill 版本 V3.1.1 → V3.1.2；
- SDK 产物、源码包、对接 Skill 与校验文件随 GitHub Release `v3.1.2` 同一批发布。

## 3.1.0 变更

- 统一版本号：SDK 与 `skill/` 对接 Skill 同为 `3.1.0`（`versionCode=6`），相对 3.0.2 仅版本号变化，SDK 功能与 API 不变；
- 合并为同一个 GitHub 大项目：根目录是 SDK，新增 `skill/SKILL.md` 对接 Skill 板块；
- SDK 产物、源码包、对接 Skill 与校验文件随 GitHub Release `v3.1.0` 同一批发布。

## 3.0.2 修复

- Xposed 适配层接管宿主前台服务时，`onDestroy` / `onTimeout` 在完成 EGK 清理后继续放行宿主原始实现，避免跳过宿主资源清理；
- 版本号升至 `3.0.2` / `versionCode=5`。

## 3.0.1 修复

- 修复「启动请求尚未落地即收到 stop / ACTION_STOP」时，迟到的 `onStartCommand` 仍可能把服务重新拉起的问题；
- 公共 `start()` / `stop()` / `onPrefsChanged()` 统一投递到主线程串行执行，并丢弃过期的异步启停任务；
- 修复 Xposed 服务 Hook 命中父类实现时，可能误接管宿主其它 Service 的问题；
- 修复 `EgkBackoff` 在超大延迟配置下的乘法溢出问题；
- 通知补发与刷新前补齐通知通道；通知存活判断同时匹配 `channelId`，避免同 ID 通知误判；
- 看门狗 `disarm` 在服务类名暂时无法解析时，使用最近一次布防的服务类名兜底取消闹钟；
- Android 15+ FGS 超时（如显式 dataSync 配额耗尽）后跳过立即自动重启，交由看门狗或下次回前台恢复，避免 `onTimeout → 重启 → 再超时` 紧循环；
- 清理旧版媒体保活、mediaPlayback 排序与 API 版本注释残留，版本号升至 `3.0.1` / `versionCode=4`。

## 相比 2.0 的变更

- **删除**：`EgkAudioKeepAlive`、`EgkWakeLock`、`EgkWifiLock` 及全部相关配置、诊断字段、Manifest 权限 `WAKE_LOCK` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK`。
- **新增**：屏幕感知通知监控、`EgkPowerGuide` 三步 ColorOS 引导、`EgkDiagnostics.backgroundRestricted` / `screenInteractive`。
- **修复**：`stop()` 后 onDestroy 自动复活；`ACTION_STOP` 未清理看门狗；`autoServiceClass()` 可能选中远端进程 Service；API 23–30 看门狗精确闹钟判断；内置服务 Android 15+ dataSync 6h 限制（改用 specialUse）。
- **版本**：3.0.0 为 `versionCode=3`；3.0.1 为 `versionCode=4`；3.0.2 为 `versionCode=5`；3.1.0 为 `versionCode=6`；3.1.2 为 `versionCode=7`；当前 3.1.3 为 `versionCode=8`（修复项见上）。

## 技术栈 / 目录

- **技术栈**：Java 8 字节码、Android SDK（minSdk 26）；构建使用 JDK 17、android-33 `android.jar`、build-tools 36.0.0 D8；Xposed 适配层编译期依赖 libxposed API 102，不随核心库分发。
- **目录**：
  - `sdk/src/main/java/io/github/elegantgeek/egk/` — 保活核心、配置、看门狗、ColorOS 引导；
  - `sdk/src/xposed/java/io/github/elegantgeek/egk/xposed/` — LSPosed 生命周期与 WebView 适配；
  - `sample/` — 纯 SDK、LSPosed 通用与 WPS 接入示例；
  - `tests/src/` — 纯 JVM 单测；
  - `skill/egk/SKILL.md` — 独立维护的 EGK 对接开发 Skill；
  - `dist/` — 构建产物；`build.sh` — 一键构建、D8 校验、单测与打包。

## 构建与运行

```bash
cd EGK
bash build.sh
```

JDK 17 + `android-33/android.jar` + build-tools 36.0.0 D8。流程：注入 `EgkBuildInfo` → 编译核心 / Xposed / AAR（内置 `proguard.txt`）→ 核心库与 Xposed 适配层 D8 校验 → 编译 sample → 运行 JVM 单测 → 打核心源码包与完整工程包（排除 `build/`）。

**验证边界**：编译、核心库与 Xposed 适配层 D8、sample 编译、6 项 JVM 单测（`EgkBackoffTest`、`EgkConfigTest`、`EgkLanAddressTest`、`EgkDiagnosticsTest`、`EgkServiceResolverTest`、`EgkPowerGuideTest`）通过；尚未在真机 / 模拟器实测，`EgkController` / `EgkWatchdog` / Xposed 生命周期的系统行为目前仅做静态审查，无设备级自动化测试。`specialUse` 前台服务类型在 Google Play 上架时需按要求申报；侧载 / 企业分发可直接使用。

## 使用注意

- `specialUse` 需要 Android 14+ 支持；旧系统自动退回两参 `startForeground`，不影响运行。
- ColorOS 上建议宿主把 `EgkPowerGuide` 三步展示给用户；系统白名单比任何代码保活都更稳定。
- 通知权限被关闭时不会无限重发，而是指数退避。
- 多进程宿主只在主进程 `init` / 安装 Hook。
- AAR 已内置 consumer `proguard.txt`；直接使用核心 jar 时请手动引用 `egk-consumer-rules.pro`。
- Android 12+ 的后台 FGS 启动限制无法仅靠 SDK 绕过：没有精确闹钟权限时 AlarmManager 只做非精确兜底，LSPosed 模式不会向目标 App 合并 JobService；系统白名单、自启动与前台恢复仍是关键。
- 本 SDK 只做后台保活，不处理宿主业务逻辑、网络协议或 UI。

## 版本与发布

- 当前版本：3.1.3（versionCode 8）
- 产物 / 下载：`dist/egk-3.1.3.aar`、`dist/egk-3.1.3.jar`、`dist/egk-xposed-3.1.3.jar`、`dist/egk-source-3.1.3.zip`、`skill/egk/SKILL.md`，以及完整工程包 `EGK-v3.1.3.zip`。
- 源码仓库：https://github.com/ElegantGeek/EGK （main）
- GitHub Release：https://github.com/ElegantGeek/EGK/releases/tag/v3.1.3 （EGK 3.1.3，SDK + skill 统一发布）。
