# EGK WebView

> EGK 的可选独立子项目（产品名 EGK WebView），可选配合 EGK 使用，依赖 EGK core 4.0.0；EGK 主体不引用、不依赖它，也不随 EGK 发布。不能单独替代 EGK。

## 功能

保活开启时避免 WebView 的 JS 定时器与异步回调被冻结，提供两种接入方式：

- **纯 SDK**：`EgkWebView.shouldBlockPause()` 返回 `Egk.isEnabled()`；`EgkWebView.pauseIfAllowed(webView)` 在保活开启时跳过暂停，否则调用 `webView.onPause()` + `webView.pauseTimers()`。
- **LSPosed**：先安装 EGK 的 `EgkXposed`（`EgkXposed.install(...)` 或 `EgkXposed.installUniversal(...)`），再调用 `EgkWebViewXposed.install(module)`；仅 Hook `WebView.onPause()` / `WebView.pauseTimers()`，`Egk.isEnabled()` 为 true 时拦截（日志记录一次），false 时放行。

## 构建产物

- `dist/egk-webview-<版本>.jar` — 纯 SDK helper，仅依赖 EGK core，不依赖 libxposed；
- `dist/egk-webview-xposed-<版本>.jar` — LSPosed 适配层，编译期依赖 libxposed API 102 + EGK core + helper；
- `egk-webview-v<版本>.zip` — 完整源码包（单根目录 `egk-webview/`，含 README、build.sh、version.properties、sdk/、dist/ 两个 jar）。

## 构建

先在仓库根目录（EGK 主体）执行 `bash build.sh` 生成 `dist/egk-4.0.0.jar`，再执行：

```bash
cd egk-webview
bash build.sh
```

构建使用 JDK 17+、android-33 `android.jar`、build-tools D8，以及根目录的 `libs/libxposed-api-102.jar`；两个 jar 均做 D8 校验。

## 接入示例

```java
// 纯 SDK：宿主自己的 WebView 暂停入口
EgkWebView.pauseIfAllowed(webView);

// LSPosed：在目标 App 进程内，先装 EGK 适配层，再装 WebView 适配层
EgkXposed.installUniversal(module, classLoader);
EgkWebViewXposed.InstallResult r = EgkWebViewXposed.install(module);
```

## 版本

- EGK WebView：**1.0.0**（`versionCode=1`）
- 依赖 EGK core：**4.0.0**
- GitHub Releases：https://github.com/ElegantGeek/EGK/releases/tag/egk-webview-v1.0.0