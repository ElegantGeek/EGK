package io.github.elegantgeek.egk.webview;

import android.webkit.WebView;

import io.github.elegantgeek.egk.Egk;

/**
 * EGK WebView 的纯 SDK 辅助入口（可选子项目，依赖 EGK 核心公开 API）。
 *
 * 保活开启时跳过 WebView 的暂停调用，避免退后台/息屏后 WebView 的 JS 定时器与
 * 异步回调被冻结；保活关闭时按宿主原有逻辑暂停。只依赖 {@link Egk#isEnabled()}。
 */
public final class EgkWebView {
    private EgkWebView() {
    }

    /** 当前是否应拦截 WebView 暂停（保活开启时返回 true）。 */
    public static boolean shouldBlockPause() {
        return Egk.isEnabled();
    }

    /**
     * 宿主自己的 WebView 暂停入口：保活开启时不执行任何操作；否则调用
     * {@code webView.onPause()} 与 {@code webView.pauseTimers()}。
     */
    public static void pauseIfAllowed(WebView webView) {
        if (webView == null || shouldBlockPause()) return;
        webView.onPause();
        webView.pauseTimers();
    }
}