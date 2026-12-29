---
name: egk
description: "V5.1.1 · 把 EGK 后台保活 SDK（含可选子项目 EGK WebView）以纯 SDK 方式接入普通 Android App 的开发执行手册：引入 AAR/jar、改代码与 Manifest、系统白名单引导、构建验证与交付；仅当用户明确要求对接/集成/升级 EGK 纯 SDK 或 EGK WebView 时使用；不用于 LSPosed 模块、其他保活方案、不修改 EGK 源码或本 Skill、不负责发版。触发词：EGK、对接 EGK、集成 EGK、EGK SDK、接保活、EGK WebView、WebView 防冻结。"
metadata:
  version: "5.1.1"
  category: "workflow"
  tags: "android, keepalive, sdk, webview, integration"
  owner: "ElegantGeek"
---

# EGK 纯 SDK 对接

只把 EGK（含可选 EGK WebView）以纯 SDK 方式接入普通 Android App；不处理 LSPosed 模块、不改 EGK 源码、不发明保活机制、不做发版或对接之外的事。

## 键

- `CLI` = Skill 同目录的伴随命令 `egk`：`egk check-src [SRC] [--webview]`、`egk build [SRC] [--webview]`、`egk audit <DST> [--json]`；退出码 0 通过（`audit` 可带 WARN）、1 有 FAIL、2 用法/IO；机械核对必须跑它，不凭肉眼跳过。命令不在 PATH 时直接执行 Skill 同目录的 `egk`。
- `SRC` = 用户指定的 EGK 仓库根（含 `version.properties`、`egk-webview/`；`dist/` 是构建产物、被 `.gitignore` 忽略，fresh clone 没有）；未指定先问，不猜。公开仓库：https://github.com/ElegantGeek/EGK （Release：https://github.com/ElegantGeek/EGK/releases ）。
- `DST` = 目标普通 Android App 工程根。
- `V` = `SRC/version.properties` 的 `versionName`；当前 SDK 基线 **5.0.1** / `versionCode=13`；`SRC` 不一致时停下告知用户，不自行改源码或本 Skill。
- `WV` = 可选子项目 EGK WebView：`SRC/egk-webview/version.properties` 基线 **2.0.1** / `versionCode=3`（`egkCoreVersion=5.0.1`），产物 `egk-webview/dist/egk-webview-$WV.jar`，独立 Release `egk-webview-v$WV`；只在用户要求 WebView 防冻结时纳入，不能替代 EGK。
- `BUILD` = 构建 EGK / EGK WebView 与前置：JDK 17+（PATH 默认 `java` 低于 17 时显式设 `JAVA_HOME` 指向 JDK 17+）、`ANDROID_HOME/platforms/android-33/android.jar`、`ANDROID_HOME/build-tools/36.0.0/lib/d8.jar`；`SRC` 根 `bash build.sh` 产出 `dist/`；纳入 `WV` 时 `egk-webview/build.sh` 需要 `dist/egk-<egkCoreVersion>.jar`；该 jar 不存在 → 停下告知用户；不改 `build.sh`。
- `TPL` = 固定通知模板：标题 `<项目名> 服务`（`.projectName("<项目名>")`，默认 EGK）、正文 `后台保活运行中`、唯一操作 `停止保活`；只能填 `.projectName(...)`，不可自定义标题/正文/按钮（旧 API 被忽略，URL 等动态内容不得进通知）。填目标 App 自己的项目名（直接取，不追问）。
- `SW` = 开关：实现 `EgkConfig.EnabledController`（`isEnabled/setEnabled`，读写宿主持久化偏好）经 `.enabledController(...)` 交给 Builder，`.enabledCallback(...)` 接收通知『停止保活』等变化；`Egk.setEnabled(boolean)` 立即切换并同步，`Egk.onEnabledChanged(boolean)` 仅在宿主自改持久化值后同步。
- `SYS` = 系统白名单前置流程（所有系统都必须先完成，不限 ColorOS）：允许后台运行 / 关闭省电优化（电池优化设为不优化）、允许自启动、最近任务加锁（ColorOS 另查应用速冻 / 睡眠待机限制）；用 `Egk.powerGuideSteps()` 展示三步并调 `openPowerGuideStep`；用户完成前不得做后台保活测试或判定 EGK 失效。

## 事实快照（5.0.1 + EGK WebView 2.0.1 + CLI 1.0.1）

- EGK 是独立通用 SDK 项目（独立版本与发布，无自身 `applicationId`），只提供纯 SDK 接入；接入后只是编进宿主 App 的库，使用宿主包名与宿主进程运行，保活对象是宿主 App 本身，不是额外启动独立 App 或独立进程，不绑定任何具体项目。
- 不包含 Xposed/LSPosed 适配层；`egk-xposed` / `libxposed` 已移除。LSPosed 模块由独立项目维护，不在本 Skill 范围。
- 只有一套 SDK 内核与一套固定通知模板（`TPL`）；WebView 防冻结为可选子项目 EGK WebView（纯 SDK helper，不随 EGK 发布）。
- 核心 `egk-$V.jar` 零第三方依赖（minSdk 26，宿主须 ≥ 26，Java 8）；AAR 自动合并内置 `EgkKeepAliveService`/`EgkWatchdogJobService`/`EgkBootReceiver`、权限与 EGK consumer `proguard.txt`；普通 App 用 AAR，纯 jar 需手抄权限与 `egk-consumer-rules.pro`。
- 内置服务默认 `specialUse|dataSync`，Android 14+ 用 `specialUse`。
- 保活：前台服务常驻通知 + 亮屏每 2s 通知检查/补发（熄屏暂停，亮屏补查）+ 销毁退避重启（最多 5 次）+ Alarm/JobScheduler/开机看门狗 + `EgkPowerGuide` 三步全系统设置引导（ColorOS 优先跳转，其他系统回落应用详情）；无音频、无 WakeLock、无 WifiLock、无 root/无障碍。
- EGK WebView（可选，依赖 EGK core `WV` 的 `egkCoreVersion`）：纯 SDK `EgkWebView.shouldBlockPause()` / `EgkWebView.pauseIfAllowed(webView)`；构建见 `BUILD`。
- `CLI` 只做机械校验与静态启发式检查（版本/产物 Manifest/`minSdk`/依赖/关键调用/红线残留）；静态结果不能替代 `SYS` 用户确认、Gradle 构建与真机验证。

## 流程

1. **取料**：确认 `SRC`、`DST` 与是否需要 `WV`；跑 `CLI` 的 `egk check-src <SRC>`（需要 `WV` 时加 `--webview`）。退出 1 且仅缺 `dist/` 产物 → 按 `BUILD` 构建（或 `egk build <SRC> [--webview]`）后重跑；基线不符、缺 `SRC` 或版本漂移 → 停下告知用户，不自行改 `SRC`。读 `SRC/README.md`、`version.properties`、`dist/`（需要 `WV` 时读 `egk-webview/README.md`、`version.properties`、`dist/`）确认与事实快照一致。出口：`check-src` 退出 0 且 `SRC`/`DST` 齐；通知模板固定不询问，仅缺项才问用户。
2. **普通 App 接入（纯 SDK）**：宿主 `minSdk ≥ 26`（低于就提高到 26，不用 `overrideLibrary` 强压；与 minSdk 更低的库组合取上限，如 EGUI 24 → 26）；引入 `dist/egk-$V.aar`；`Application.onCreate` 调 `Egk.init(app, new EgkConfig.Builder().useBuiltInService().projectName("<自己的项目名>")/*开关*/.build())`；开关用 `SW`（持久化时 Builder 加 `.enabledController(...)` / `.enabledCallback(...)`）；`Activity.onResume` 调 `Egk.onForegroundActivity(this, Egk.isEnabled())`；Android 13+ 运行时申请 `POST_NOTIFICATIONS`；权限为 `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`FOREGROUND_SERVICE_SPECIAL_USE`、`POST_NOTIFICATIONS`、`RECEIVE_BOOT_COMPLETED`。出口：代码与 Manifest 落盘 → 第 3 步。
3. **系统白名单引导与 WebView**：设置页展示 `Egk.powerGuideSteps()`，按钮调 `Egk.openPowerGuideStep(ctx, EgkPowerGuide.STEP_BATTERY/STEP_AUTO_START/STEP_RECENT_LOCK)`，返回 false 就显示 `Step.path`；引导用户先完成 `SYS` 三步；纳入 `WV` 时加 `egk-webview/dist/egk-webview-$WV.jar`，宿主 WebView 暂停入口改调 `EgkWebView.pauseIfAllowed(webView)`（或按 `EgkWebView.shouldBlockPause()` 放行/暂停）。出口：`SYS` 引导入口落盘 → 第 4 步。
4. **验证**：先确认 `SYS` 已由用户完成（所有系统；未完成不得做后台保活测试或判定 SDK 失效）；跑 `CLI` 的 `egk audit <DST>`（FAIL 必须修到 0；WARN 逐项核对）；再跑 `DST` 的构建/测试（Gradle）；检查 AAR Manifest 合并结果（含宿主 `minSdk ≥ 26`）、consumer rules；确认 `TPL`、`SW`、`SYS`、禁止项无违背；真机项（通知权限、划掉通知重发、息屏/亮屏、最近任务清理、重启、Android 14/15 `specialUse`、WV 开启时 WebView 不被暂停）无法执行就明确列给用户。出口：`audit` 无 FAIL，`SYS` 已完成或明确待用户完成，构建通过，未验证项已标注 → 第 5 步。
5. **交付**：汇报改动文件、使用的 EGK 版本与产物（含 `WV` 及对应 Release）、`CLI` 结果（`check-src` / `audit` / 构建命令与退出码）、未验证真机项、目标 App 的 `SYS` 三步路径（所有系统）与是否已完成；不修改 `SRC` 或本 Skill。出口：用户能照单集成、先配置系统白名单再验证。

## 红线

- 不重新引入音频保活、WakeLock、WifiLock、root 特权、无障碍服务，也不为了后台启动绕过系统权限限制。
- `TPL` 不可改：只填 `.projectName(...)`，不自定义标题/正文/按钮，不把 URL 等动态内容写进通知；不引导宿主自建通知承载自定义标题/URL，也不在宿主业务代码里补 WakeLock/音频保活。
- `SYS` 是所有系统的保活验证前置：必须先让用户完成系统白名单配置再测保活；未完成前不得判定 EGK 失效或将系统冻结归为 SDK 问题。
- 只做纯 SDK 接入：不得引入或要求 `egk-xposed`、`libxposed` 或任何 LSPosed 模块 Hook；用户要求 LSPosed 模块接入时停下告知不在本 Skill 范围。
- WebView 防冻结只走 `egk-webview/` 纯 SDK helper（`WV`），不改 EGK 核心去加 WebView 逻辑，不把 WebView 代码并入 EGK 主体；`WV` 不能替代 EGK。
- 不改 `SRC` 源码，不改本 Skill，不负责发版；不编造真机已验证；不写死本机绝对路径；不把 `RELEASE.md`、`.egr-cloud.json`、密钥写进目标工程或公开仓库。
- `CLI` 的 FAIL 不得跳过或伪造；`audit` 的 WARN 不得无视；未跑 `check-src` 与 `audit` 不得声称接入完成。
- 本 Skill 只负责纯 SDK 对接 EGK；遇到 SRC 版本变化、SDK 缺陷或对接外需求 → 停下告知用户。