---
name: egk
description: "V3.1.3 · 把 EGK 后台保活 SDK 对接到普通 Android App 或 LSPosed 模块的开发执行手册：选模式、改代码与 Manifest、构建验证、交付 ColorOS 引导和真机测试清单，并在 EGK 版本变化时按 SRC 事实同步本 Skill；仅当用户明确要求对接/集成/升级 EGK 或同步 EGK skill 时使用；不用于其他保活方案、不修改 EGK 源码本身、不负责发版。触发词：EGK、对接 EGK、集成 EGK、EGK SDK、接保活、LSPosed 保活 SDK、同步 EGK skill。"
metadata:
  version: "3.1.3"
  category: "workflow"
  tags: "android, keepalive, sdk, lsposed, integration"
  owner: "ElegantGeek"
---

# EGK 对接

把 EGK 保活 SDK 接入目标工程；只做对接，不改 EGK 源码、不发明新的保活机制。

## 键

- `SRC` = 用户指定的 EGK 仓库根（含 `version.properties` 与 `dist/`）；未指定先问，不猜。公开仓库：https://github.com/ElegantGeek/EGK （Release：https://github.com/ElegantGeek/EGK/releases ）。
- `DST` = 目标 App 或 LSPosed 模块工程根。
- `MODE` = `sdk`（普通 App 内嵌）/ `xposed`（LSPosed 模块复用宿主 FGS）/ `mixed`（目标 App 已内嵌 EGK 核心）。
- `V` = `SRC/version.properties` 的 `versionName`；当前 SDK 基线 **3.1.3** / `versionCode=8`（相对 3.0.2 仅版本号变化，API 与保活机制不变）；`SRC` 版本更高时先按源码事实更新本 Skill 再执行。

## 事实快照（3.1.3）

- 核心 `egk-$V.jar` 零第三方依赖；AAR 自动合并内置 Service、权限、`EGK` consumer `proguard.txt`；普通 App 用 AAR，纯 jar 需手抄权限与 `egk-consumer-rules.pro`。
- `xposed` 层 `egk-xposed-$V.jar` 仅编译期依赖 libxposed API 102；接管 Application/Activity/Service 生命周期与 WebView `onPause()/pauseTimers()`；`onDestroy/onTimeout` 保留宿主原始实现。
- 内置服务默认 `specialUse|dataSync`，Android 14+ 用 `specialUse`；`autoServiceClass()` 按 内置 > specialUse > dataSync > 其他 FGS > 普通 Service 挑宿主主进程 Service。
- 保活：前台服务常驻通知 + 亮屏每 2s 通知检查/补发（熄屏暂停，亮屏补查）+ 销毁退避重启（最多 5 次）+ Alarm/JobScheduler/开机看门狗 + `EgkPowerGuide` 三步 ColorOS 引导；无音频、无 WakeLock、无 WifiLock、无 root/无障碍。

## 流程

1. **取料**：确认 `SRC`、`DST`、`MODE`；读 `SRC/README.md`、`version.properties`、`dist/`；若与「事实快照」不一致 → 先更新本 Skill 的版本与事实，再继续。出口：`SRC`/`DST`/`MODE` 齐即直接执行，通知文案、开关默认值等取默认不问；仅这三项缺项才问用户。
2. **定模式**：目标 App 已内嵌核心 → `mixed` 第 6 步；普通 App → `sdk` 第 3 步；LSPosed 模块且目标 App 未内嵌核心、宿主已有 FGS → `xposed` 第 5 步；宿主无 FGS → `sdk` 第 3 步。出口：`MODE` 与入口步确定。
3. **纯 SDK 接入（sdk）**：引入 `dist/egk-$V.aar`；`Application.onCreate` 调 `Egk.init(app, new EgkConfig.Builder().useBuiltInService()/*通知、开关*/.build())`；`Activity.onResume` 调 `Egk.onForegroundActivity(this, Egk.isEnabled())`；开关用 `Egk.setEnabled(boolean)` 或宿主持久化后 `Egk.onEnabledChanged(boolean)`；Android 13+ 运行时申请 `POST_NOTIFICATIONS`；权限为 `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`FOREGROUND_SERVICE_SPECIAL_USE`、`POST_NOTIFICATIONS`、`RECEIVE_BOOT_COMPLETED`。出口：代码与 Manifest 落盘 → 第 4 步。
4. **纯 SDK 的 WebView 与系统引导**：宿主的 WebView 暂停入口按 `Egk.shouldBlockWebViewPause()` 跳过 `onPause()/pauseTimers()`，或在调用前执行 `resumeTimers()` + `onResume()`；设置页展示 `Egk.powerGuideSteps()`，按钮调 `Egk.openPowerGuideStep(ctx, 0/1/2)`，返回 false 就显示 `Step.path`。出口：完成 → 第 7 步。
5. **LSPosed 接入（xposed）**：模块工程加入 `dist/egk-$V.jar` + `dist/egk-xposed-$V.jar`，libxposed API 102 仅 `compileOnly`；在目标包主进程的 `onPackageReady` 里先 `Egk.init(new EgkConfig.Builder().autoServiceClass()`（或显式 `serviceClassName("宿主已有FGS类名")`）加通知/开关配置 `.build())`，再 `EgkXposed.installUniversal(module, classLoader)`（需指定类名时用 `EgkXposed.install(module, cl, appClass, activityClass, serviceClass)`）；不要自写保活 Hook；需要持久开关时实现 `EgkConfig.EnabledController`。出口：模块编译通过 → 第 7 步；`autoServiceClass()` 解析不到宿主 FGS → 改用 `sdk` 回第 3 步。
6. **混合模式（mixed）**：目标 App 已内嵌核心库时只保留宿主的 `Egk.init/onForegroundActivity` 等调用；模块不要再打包 `egk-xposed`，避免双重 Hook；只为读取状态时才用 `Egk.diagnostics()` / `Egk.isEnabled()`。出口：完成 → 第 7 步。
7. **验证**：跑 `DST` 的构建/测试（Gradle；EGK 自身 `bash build.sh`）；检查 AAR Manifest 合并结果、consumer rules、LSPosed 主进程作用域与 `InstallResult`；确认禁止项无新增；真机项（ColorOS 三步白名单、通知权限、划掉通知重发、息屏/亮屏、最近任务清理、重启、Android 14/15 `specialUse`、Xposed 目标 App 重启/更新）无法执行就明确列给用户。出口：构建通过，未验证项已标注 → 第 8 步。
8. **交付**：汇报 `MODE`、改动文件、使用的 EGK 版本与产物、已跑命令、未验证真机项、ColorOS 三步路径；若更新了本 Skill 一并说明。出口：用户能照单集成和验证。

## 红线

- 不重新引入音频保活、WakeLock、WifiLock、root 特权、无障碍服务，也不为了后台启动绕过系统权限限制。
- LSPosed 模式不能调用 `useBuiltInService()`：模块 APK 的 Service 不会合并进目标 App Manifest，只能复用宿主已有 FGS，或让目标 App 走纯 SDK；不给目标 App 加 Manifest 组件或权限。
- 不改 `SRC` 业务代码（用户明确要求修 EGK 本身才改）；不编造真机已验证；不写死本机绝对路径；不把 `RELEASE.md`、`.egr-cloud.json`、密钥写进目标工程或公开仓库。
- 每次执行前以 `SRC/README.md` 与 `version.properties` 为准；本 Skill 只维护对接事实与流程。