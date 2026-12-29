# EGK WebView

> EGK 的可选独立子项目（产品名 EGK WebView），纯 SDK 辅助组件，依赖 EGK core 5.0.1；EGK 主体不引用、不依赖它，也不随 EGK 发布。不能单独替代 EGK。仅面向普通 App 的纯 SDK 接入，不包含 LSPosed/Xposed 适配层。

## 功能

保活开启时避免 WebView 的 JS 定时器与异步回调被冻结：

- `EgkWebView.shouldBlockPause()` 返回 `Egk.isEnabled()`；
- `EgkWebView.pauseIfAllowed(webView)` 在保活开启时跳过暂停，否则调用 `webView.onPause()` + `webView.pauseTimers()`。

## 构建产物

- `dist/egk-webview-<版本>.jar` — 纯 SDK helper，仅依赖 EGK core；
- `egk-webview-v<版本>.zip` — 完整源码包（单根目录 `egk-webview/`，含 README、build.sh、version.properties、sdk/、dist/）。

## 构建

先在仓库根目录（EGK 主体）执行 `bash build.sh` 生成 `dist/egk-5.0.1.jar`，再执行：

```bash
cd egk-webview
bash build.sh
```

构建使用 JDK 17+、android-33 `android.jar`、build-tools D8；生成的 jar 做 D8 校验。

## 接入示例

```java
// 纯 SDK：宿主自己的 WebView 暂停入口
EgkWebView.pauseIfAllowed(webView);
```

## 版本

- EGK WebView：**2.0.1**（`versionCode=3`）
- 依赖 EGK core：**5.0.1**
- GitHub Releases：https://github.com/ElegantGeek/EGK/releases/tag/egk-webview-v2.0.1
