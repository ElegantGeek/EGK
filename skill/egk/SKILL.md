---
name: egk
description: "V4.1.1 · 把 EGK 后台保活 SDK（含可选子项目 EGK WebView）对接到普通 Android App 或 LSPosed 模块的开发执行手册：选模式、改代码与 Manifest、构建验证、交付全系统设置引导和真机测试清单；仅当用户明确要求对接/集成/升级 EGK 或 EGK WebView 时使用；不用于其他保活方案、不修改 EGK 源码或本 Skill、不负责发版。触发词：EGK、对接 EGK、集成 EGK、EGK SDK、接保活、LSPosed 保活 SDK、EGK WebView、WebView 防冻结。"
metadata:
  version: "4.1.1"
  category: "workflow"
  tags: "android, keepalive, sdk, lsposed, webview, integration"
  owner: "ElegantGeek"
---

# EGK 对接

只把 EGK（含可选 EGK WebView）接入目标工程；不改 EGK 源码、不发明保活机制、不做发版或对接之外的事。

## 键

- `SRC` = 用户指定的 EGK 仓库根（含 `version.properties`、`egk-webview/`；`dist/` 是构建产物、被 `.gitignore` 忽略，fresh clone 没有）；未指定先问，不猜。公开仓库：https://github.com/ElegantGeek/EGK （Release：https://github.com/ElegantGeek/EGK/releases ）。
- `DST` = 目标 App 或 LSPosed 模块工程根。
- `MODE` = `sdk`（普通 App 内嵌）/ `xposed`（LSPosed 模块复用宿主 FGS）/ `mixed`（目标 App 已内嵌 EGK 核心）。
- `V` = `SRC/version.properties` 的 `versionName`；当前 SDK 基线 **4.0.1** / `versionCode=11`；`SRC` 不一致时停下告知用户，不自行改源码或本 Skill。
- `WV` = 可选子项目 EGK WebView：`SRC/egk-webview/version.properties` 基线 **1.0.0** / `versionCode=1`（`egkCoreVersion=4.0.0`），产物 `egk-webview/dist/egk-webview-$WV.jar`、`egk-webview/dist/egk-webview-xposed-$WV.jar`，独立 Release `egk-webview-v$WV`；只在用户要求 WebView 防冻结时纳入，不能替代 EGK。
- `BUILD` = 构建 EGK / EGK WebView 与前置：JDK 17+（PATH 默认 `java` 低于 17 时显式设 `JAVA_HOME` 指向 JDK 17+）、`ANDROID_HOME/platforms/android-33/android.jar`、`ANDROID_HOME/build-tools/36.0.0/lib/d8.jar`、`libs/libxposed-api-102.jar`；`SRC` 根 `bash build.sh` 产出 `dist/`；纳入 `WV` 时 `egk-webview/build.sh` 需要 `dist/egk-<egkCoreVersion>.jar`；该 jar 不存在（如 `egkCoreVersion` ≠ `V`）→ 停下告知用户；不改 `build.sh`。
- `TPL` = 固定通知模板：标题 `<项目名> 服务`（`.projectName("<项目名>")`，默认 EGK）、正文 `后台保活运行中`、唯一操作 `停止保活`；只能填 `.projectName(...)`，不可自定义标题/正文/按钮（旧 API 被忽略，URL 等动态内容不得进通知）。`sdk` 填目标 App 自己的项目名（直接取，不追问）；`xposed` 填**目标应用的项目名/显示名**，绝不填 LSPosed 模块自身名。
- `SW` = 开关：实现 `EgkConfig.EnabledController`（`isEnabled/setEnabled`，读写宿主持久化偏好）经 `.enabledController(...)` 交给 Builder，`.enabledCallback(...)` 接收通知『停止保活』等变化；`Egk.setEnabled(boolean)` 立即切换并同步，`Egk.onEnabledChanged(boolean)` 仅在宿主自改持久化值后同步。
- `RUN` = `xposed` 运行位置与禁项：模块只把 EGK 注入目标 App 主进程，由目标 App 进程内已有 FGS 运行保活（不是模块 APK/模块进程自己运行）；模块 APK 的 Service 不会合并进目标 App Manifest，不得调用 `useBuiltInService()`、不得自起 Service 或发保活通知、不给目标 App 加 Manifest 组件或权限；宿主无 FGS 时模块不能兜底，只能由目标 App 自身接入纯 SDK（需改目标 App），做不到就停下告知用户。
- `SYS` = 系统白名单前置流程（所有系统、所有模式都必须先完成，不限 ColorOS）：允许后台运行 / 关闭省电优化（电池优化设为不优化）、允许自启动、最近任务加锁（ColorOS 另查应用速冻 / 睡眠待机限制）；`sdk`/`mixed` 用 `Egk.powerGuideSteps()` 展示三步并调 `openPowerGuideStep`，`xposed` 也在模块界面/说明给出目标 App 的这三步；用户完成前不得做后台保活测试或判定 EGK 失效。

## 事实快照（4.0.1 + EGK WebView 1.0.0）

- EGK 是独立通用 SDK 项目（独立版本与发布，无自身 `applicationId`）；接入后只是编进宿主 App 的库，使用宿主包名与宿主进程运行，保活对象是宿主 App 本身，不是额外启动独立 App 或独立进程，不绑定任何具体项目。
- 只有一套 SDK 内核与一套固定通知模板（`TPL`），普通 App / LSPosed 只是接入方式不同；WebView 防冻结已从核心拆出（`Egk.shouldBlockWebViewPause()` 与 `EgkXposed` 的 WebView Hook 已移除）为可选子项目 EGK WebView，EGK 主体不引用、不依赖、不随包发布。
- 核心 `egk-$V.jar` 零第三方依赖（minSdk 26，宿主须 ≥ 26，Java 8）；AAR 自动合并内置 `EgkKeepAliveService`/`EgkWatchdogJobService`/`EgkBootReceiver`、权限与 EGK consumer `proguard.txt`；普通 App 用 AAR，纯 jar 需手抄权限与 `egk-consumer-rules.pro`。
- `xposed` 层 `egk-xposed-$V.jar` 仅编译期依赖 libxposed API 102；接管 Application/Activity/Service 生命周期（`onDestroy/onTimeout` 保留宿主原始实现），不含 WebView Hook；它只负责注入目标 App 进程。
- 内置服务默认 `specialUse|dataSync`，Android 14+ 用 `specialUse`；`autoServiceClass()` 按 内置 > specialUse > dataSync > 其他 FGS > 普通 Service 挑宿主主进程 Service（排除 `:remote` 等非主进程与看门狗 JobService）。
- 保活：前台服务常驻通知 + 亮屏每 2s 通知检查/补发（熄屏暂停，亮屏补查）+ 销毁退避重启（最多 5 次）+ Alarm/JobScheduler/开机看门狗 + `EgkPowerGuide` 三步全系统设置引导（ColorOS 优先跳转，其他系统回落应用详情）；无音频、无 WakeLock、无 WifiLock、无 root/无障碍。
- EGK WebView（可选，依赖 `WV` 的 `egkCoreVersion`）：纯 SDK `EgkWebView.shouldBlockPause()` / `EgkWebView.pauseIfAllowed(webView)`；LSPosed 侧 `EgkWebViewXposed.install(module)` 只 Hook `WebView.onPause()`/`pauseTimers()`，`Egk.isEnabled()` 为 true 时拦截；构建见 `BUILD`。

## 流程

1. **取料**：确认 `SRC`、`DST`、`MODE` 与是否需要 `WV`；`SRC/dist/` 不存在（或需要 `WV` 且 `egk-webview/dist/` 不存在）→ 先按 `BUILD` 构建；读 `SRC/README.md`、`version.properties`、`dist/`（需要 WV 时读 `egk-webview/README.md`、`version.properties`、`dist/`）。`SRC` 与事实快照不一致 → 停下告知用户；一致 → 执行。出口：`SRC`/`DST`/`MODE` 齐；通知模板固定不询问，仅缺项才问用户。
2. **定模式**：目标 App 已内嵌核心 → `mixed` 第 6 步；普通 App → `sdk` 第 3 步；LSPosed 模块且目标 App 未内嵌核心、宿主已有 FGS → `xposed` 第 5 步；宿主无 FGS → 模块不能兜底，只能由目标 App 自身接入纯 `sdk`（第 3 步，需改目标 App），做不到就停下告知用户。出口：`MODE` 与入口步确定。
3. **普通 App（sdk）**：宿主 `minSdk ≥ 26`（低于就提高到 26，不用 `overrideLibrary` 强压；与 minSdk 更低的库组合取上限，如 EGUI 24 → 26）；引入 `dist/egk-$V.aar`；`Application.onCreate` 调 `Egk.init(app, new EgkConfig.Builder().useBuiltInService().projectName("<自己的项目名>")/*开关*/.build())`；开关用 `SW`（持久化时 Builder 加 `.enabledController(...)` / `.enabledCallback(...)`）；`Activity.onResume` 调 `Egk.onForegroundActivity(this, Egk.isEnabled())`；Android 13+ 运行时申请 `POST_NOTIFICATIONS`；权限为 `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`FOREGROUND_SERVICE_SPECIAL_USE`、`POST_NOTIFICATIONS`、`RECEIVE_BOOT_COMPLETED`。出口：代码与 Manifest 落盘 → 第 4 步。
4. **普通 App 的系统白名单引导与 WebView**：设置页展示 `Egk.powerGuideSteps()`，按钮调 `Egk.openPowerGuideStep(ctx, EgkPowerGuide.STEP_BATTERY/STEP_AUTO_START/STEP_RECENT_LOCK)`，返回 false 就显示 `Step.path`；先引导用户完成 `SYS` 三步；纳入 `WV` 时加 `egk-webview/dist/egk-webview-$WV.jar`，宿主 WebView 暂停入口改调 `EgkWebView.pauseIfAllowed(webView)`（或按 `EgkWebView.shouldBlockPause()` 放行/暂停）。出口：`SYS` 引导入口落盘 → 第 7 步。
5. **LSPosed（xposed）**：模块工程加入 `dist/egk-$V.jar` + `dist/egk-xposed-$V.jar`，libxposed API 102 仅 `compileOnly`；在目标包主进程的 `onPackageReady` 里先 `Egk.init(new EgkConfig.Builder().autoServiceClass()`（或显式 `serviceClassName("宿主已有FGS类名")`）加 `.projectName("<目标应用项目名>")`（`TPL`）与开关 `SW` `.build())`，再 `EgkXposed.installUniversal(module, classLoader)`（需指定类名时用 `EgkXposed.install(module, cl, appClass, activityClass, serviceClass)`）；不要自写保活 Hook；纳入 `WV` 时加 `egk-webview/dist/egk-webview-$WV.jar` + `egk-webview/dist/egk-webview-xposed-$WV.jar`，在 `EgkXposed` 安装后同进程调 `EgkWebViewXposed.install(module)`；在模块管理页/说明给出目标 App 的 `SYS` 三步并先完成配置；运行位置与禁项：`RUN`。出口：模块编译通过、`SYS` 入口已交付 → 第 7 步；`autoServiceClass()` 解析不到宿主 FGS → 模块不得改用 `useBuiltInService()` 兜底，只能让目标 App 自身接入纯 `sdk`（回第 3 步，需改目标 App），做不到就停下告知用户。
6. **混合（mixed）**：目标 App 已内嵌核心库时只保留宿主的 `Egk.init/onForegroundActivity` 等调用；模块不要再打包 `egk-xposed` 或 `egk-webview-xposed`，避免双重 Hook；只为读取状态时才用 `Egk.diagnostics()` / `Egk.isEnabled()`；先确认目标 App 已完成 `SYS` 三步；需要 `WV` 时在目标 App 内用纯 SDK `EgkWebView`。出口：完成 → 第 7 步。
7. **验证**：跑 `DST` 的构建/测试（Gradle）；检查 AAR Manifest 合并结果（含宿主 `minSdk ≥ 26`）、consumer rules、LSPosed 主进程作用域与 `InstallResult`（含 `EgkWebViewXposed.InstallResult`）；确认 `TPL`、`SW`、`RUN`、禁止项无违背；后台保活测试前先确认 `SYS` 已由用户完成（未完成只做构建/代码验证，不做保活测试或判定 SDK 失效）；真机项（通知权限、划掉通知重发、息屏/亮屏、最近任务清理、重启、Android 14/15 `specialUse`、Xposed 目标 App 重启/更新、WV 开启时 WebView 不被暂停）无法执行就明确列给用户。出口：`SYS` 已完成或明确待用户完成，构建通过，未验证项已标注 → 第 8 步。
8. **交付**：汇报 `MODE`、改动文件、使用的 EGK 版本与产物（含 `WV` 及对应 Release）、已跑命令、未验证真机项、目标 App 的 `SYS` 三步路径（所有系统）与是否已完成；不修改 `SRC` 或本 Skill。出口：用户能照单集成、先配置系统白名单再验证。

## 红线

- 不重新引入音频保活、WakeLock、WifiLock、root 特权、无障碍服务，也不为了后台启动绕过系统权限限制。
- `TPL` 不可改：只填 `.projectName(...)`，不自定义标题/正文/按钮，不把 URL 等动态内容写进通知；不引导宿主自建通知承载自定义标题/URL，也不在宿主业务代码里补 WakeLock/音频保活。
- `RUN` 是硬约束：LSPosed 不得调用 `useBuiltInService()`、不得自起 Service 或发保活通知、不给目标 App 加 Manifest 组件或权限；不得自写保活或 WebView Hook。
- `SYS` 是所有系统、所有模式的保活验证前置：必须先让用户完成系统白名单配置再测保活；未完成前不得判定 EGK 失效或将系统冻结归为 SDK 问题。
- WebView 防冻结只走 `egk-webview/` 子项目（`WV`），不改 EGK 核心去加 WebView 逻辑，不把 WebView 代码并入 EGK 主体；`WV` 不能替代 EGK。
- 不改 `SRC` 源码，不改本 Skill，不负责发版；不编造真机已验证；不写死本机绝对路径；不把 `RELEASE.md`、`.egr-cloud.json`、密钥写进目标工程或公开仓库。
- 本 Skill 只负责对接 EGK；遇到 SRC 版本变化、SDK 缺陷或对接外需求 → 停下告知用户。