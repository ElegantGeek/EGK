# EGK 变更记录

## 5.0.3（2026-12-30）

- `EgkPowerGuide` 改为纯通用系统引导：`STEP_BATTERY` 直接用系统标准 `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 申请忽略电池优化（失败回落电池优化列表、再回落应用详情）；`STEP_AUTO_START` 优先尝试系统自启动管理页、找不到统一回落应用详情；`STEP_RECENT_LOCK` 仅文字引导；
- 移除引导文案中的厂商专属路径与提醒；Manifest 增加 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`；
- EGK WebView 同步升到 2.0.3（`versionCode=5`，`egkCoreVersion=5.0.3`）；egk Skill / CLI 同步 5.1.3 / 1.0.3。

## 5.0.2（2026-12-30）

- 仅文档 / 注释与打包整理：当前 README 与 Skill 收敛为当前能力，历史变更移入 `CHANGELOG.md`；清理零 Hook 等旧表述；SDK 完整工程包纳入 `CHANGELOG.md`；
- 无 API、保活行为或产物二进制行为变更；EGK WebView 同步升到 2.0.2（`versionCode=4`，`egkCoreVersion=5.0.2`）。

## 5.0.1（2026-12-29）

- `EgkPowerGuide` 最近任务步骤文案明确为「所有系统都必须锁定最近任务卡片」，与全系统白名单前置流程一致；
- 修复测试版本引用（`EgkDiagnosticsTest` 改用 `Egk.VERSION`），清理 `EgkConfig` / `Egk` 注释中的旧术语；
- EGK WebView 同步升到 2.0.1（`versionCode=3`，`egkCoreVersion=5.0.1`），helper API 不变；
- 无 API 或保活行为破坏性变更。

## 5.0.0（2026-12-28）

- 移除 LSPosed / Xposed 适配层：删除 `egk-xposed-<版本>.jar`、`sdk/src/xposed/`（`EgkXposed`）、`sample/UniversalEgkSample.java` 与 `libs/libxposed-api-102.jar`；EGK SDK 只保留纯 SDK（AAR / 核心 jar）；
- EGK WebView 同步收窄为纯 SDK 辅助（2.0.0），移除 `egk-webview-xposed` 适配层与 Xposed 源码；
- Skill 收窄为普通 App 纯 SDK 对接（V5.0.0），不再覆盖 LSPosed 模块接入；
- 核心保活能力、固定通知模板、配置项与全系统系统设置引导保持兼容，无其他破坏性行为变更。

## 4.0.1（2026-12-27）

- `EgkPowerGuide` 改为全系统通用表述，三步引导适用于所有 Android 系统；早期版本曾对个别系统优先跳转，其他系统回落应用详情与通用文字路径；
- 文档明确系统白名单配置是所有系统、所有接入模式的保活验证前置，必须先完成再测试 / 判定失败；
- 无 API 或保活行为破坏性变更。

## 4.0.0（2026-12-25）

- 主体收窄为通用保活：移除 `Egk.shouldBlockWebViewPause()`、`EgkXposed` 中的 WebView Hook、`Options` 以及带 `Options` 的安装重载；WebView 防冻结能力拆为独立子项目 **EGK WebView**（`egk-webview/`），EGK 主体不引用、不依赖、不随包发布；
- 移除与保活无关的局域网地址工具 `EgkLanAddress` 及其单测（JVM 单测 6 项→5 项）；移除特定应用示例 `WpsNoteEgkSample` 及文档中的特定应用残留；
- 固定通知模板、配置项与保活行为不变。

## 更早版本

- **3.2.0** / versionCode 9：保活通知改为固定模板（`<项目名> 服务` / `后台保活运行中` / `停止保活`）；历史 Release 见 https://github.com/ElegantGeek/EGK/releases/tag/v3.2.0
- **3.1.3** / versionCode 8：版本对齐更新；历史 Release 见 https://github.com/ElegantGeek/EGK/releases/tag/v3.1.3
- **3.1.2** / versionCode 7：SDK 与 Skill 目录结构修正；历史 Release 见 https://github.com/ElegantGeek/EGK/releases/tag/v3.1.2
- **3.1.0** / versionCode 6：统一仓库基线；历史 Release 见 https://github.com/ElegantGeek/EGK/releases/tag/v3.1.0
- **3.0.2** / versionCode 5：修复 Xposed 接管宿主服务时 `onDestroy` / `onTimeout` 保留宿主原始实现；
- **3.0.1** / versionCode 4：修复启停竞态、Xposed 服务 Hook 误命中、退避溢出、通知重发与看门狗取消；移除旧媒体保活残留；
- **3.0.0** / versionCode 3：彻底移除音频保活、WakeLock、WifiLock；新增屏幕感知通知监控、`EgkPowerGuide` 与诊断字段；
- 更早版本见 GitHub Releases 历史记录。
