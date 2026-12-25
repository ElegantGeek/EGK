package io.github.elegantgeek.egk.webview.xposed;

import android.util.Log;
import android.webkit.WebView;

import java.lang.reflect.Method;

import io.github.elegantgeek.egk.Egk;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * EGK WebView 的 libxposed API 102 适配层（LSPosed 模式，可选子项目）。
 *
 * 仅 Hook {@code WebView.onPause()} 与 {@code WebView.pauseTimers()}：
 * 保活开启时拦截，避免退后台/息屏后 WebView 的 JS 定时器与回调队列被冻结；
 * 保活关闭时原样放行。需先安装 EGK 的 {@code EgkXposed} 并完成 {@link Egk#init}。
 */
public final class EgkWebViewXposed {
    private static final String TAG = "EgkWebViewXposed";
    private static volatile boolean sOnPauseLogged;
    private static volatile boolean sPauseTimersLogged;

    private EgkWebViewXposed() {
    }

    /** 各 Hook 安装结果，便于宿主日志/自检。 */
    public static final class InstallResult {
        public boolean onPauseHooked;
        public boolean pauseTimersHooked;

        public int count() {
            int n = 0;
            if (onPauseHooked) n++;
            if (pauseTimersHooked) n++;
            return n;
        }
    }

    /** 安装 WebView 暂停拦截 Hook；需在目标 App 进程内调用。 */
    public static InstallResult install(XposedModule module) {
        InstallResult result = new InstallResult();
        if (module == null) return result;

        try {
            Method onPause = WebView.class.getDeclaredMethod("onPause");
            module.hook(onPause)
                    .setId("egk.webview.onPause")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        if (Egk.isEnabled()) {
                            if (!sOnPauseLogged) {
                                sOnPauseLogged = true;
                                log("blocked WebView.onPause (EGK keepalive)");
                            }
                            return null;
                        }
                        return chain.proceed();
                    });
            result.onPauseHooked = true;
            log("hooked WebView.onPause (EGK WebView)");
        } catch (Throwable t) {
            log("hook WebView.onPause failed: " + t);
        }

        try {
            Method pauseTimers = WebView.class.getDeclaredMethod("pauseTimers");
            module.hook(pauseTimers)
                    .setId("egk.webview.pauseTimers")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        if (Egk.isEnabled()) {
                            if (!sPauseTimersLogged) {
                                sPauseTimersLogged = true;
                                log("blocked WebView.pauseTimers (EGK keepalive)");
                            }
                            return null;
                        }
                        return chain.proceed();
                    });
            result.pauseTimersHooked = true;
            log("hooked WebView.pauseTimers (EGK WebView)");
        } catch (Throwable t) {
            log("hook WebView.pauseTimers failed: " + t);
        }

        log("installed webview hooks=" + result.count());
        return result;
    }

    private static void log(String msg) {
        try {
            Log.i(TAG, msg);
        } catch (Throwable ignored) {
        }
    }
}