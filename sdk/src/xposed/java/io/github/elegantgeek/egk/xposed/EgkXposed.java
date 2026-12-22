package io.github.elegantgeek.egk.xposed;

import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.app.Service;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.util.Log;
import android.webkit.WebView;

import java.lang.reflect.Method;

import io.github.elegantgeek.egk.Egk;
import io.github.elegantgeek.egk.EgkConfig;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * EGK 的 libxposed API 102 适配层（LSPosed 模式）。
 *
 * 负责把 SDK 接到目标 App（宿主）的生命周期上：
 * <ul>
 *   <li>{@code Application.attachBaseContext} / 应用类 {@code onCreate}：尽早 attachContext；</li>
 *   <li>{@code Instrumentation.callActivityOnResume}（通用，无需知道 Activity 类名）或指定 Activity {@code onResume}：
 *       宿主回到前台时按开关拉起/关闭保活；</li>
 *   <li>被接管的 ForegroundService：{@code onStartCommand / onDestroy / onTimeout} 路由到 SDK；</li>
 *   <li>{@code WebView.onPause()} / {@code WebView.pauseTimers()}：
 *       保活开启时拦截，避免退后台/息屏后 JS 定时器与异步回调队列被冻结。</li>
 * </ul>
 *
 * 两种安装方式：
 * <pre>
 * // 1) 知道类名（完全可控）
 * EgkXposed.install(module, classLoader, "com.app.MyApplication", "com.app.MainActivity", "com.app.MyFgsService");
 * // 2) 通用零配置（配合 EgkConfig.Builder#autoServiceClass()）：自动解析 Application / Activity / FGS
 * EgkXposed.installUniversal(module, classLoader);
 * </pre>
 * 宿主需在调用本类前完成 {@link Egk#init(EgkConfig)}；多进程宿主只在主进程安装。
 *
 * 重要：本适配层只负责把 Hook 安装进目标 App 进程；保活初始化、通知与前台服务都在目标 App
 * 进程内由目标 App 自己的已有 FGS 运行，不是 LSPosed 模块 APK / 模块进程自己运行保活。
 * 配置的 {@code projectName} 必须填写目标 App 的项目名/显示名，不得填写 LSPosed 模块自身名。
 */
public final class EgkXposed {
    private static final String TAG = "EgkXposed";
    /** Hook 标识前缀（EGK）。 */
    private static final String ID = "egk.";
    private static volatile boolean sWebViewPauseLogged;
    private static volatile boolean sWebViewTimersLogged;

    private EgkXposed() {
    }

    /** 安装选项。 */
    public static final class Options {
        /** 是否拦截 WebView.onPause() / pauseTimers()（默认 true，避免后台冻结 JS 定时器与回调）。 */
        public boolean blockWebViewPause = true;

        public Options blockWebViewPause(boolean value) {
            this.blockWebViewPause = value;
            return this;
        }
    }

    /** 各 Hook 安装结果，便于宿主日志/自检。 */
    public static final class InstallResult {
        public boolean applicationHooked;
        public boolean baseApplicationHooked;
        public boolean activityHooked;
        public boolean instrumentationResumeHooked;
        public boolean serviceStartHooked;
        public boolean serviceDestroyHooked;
        public boolean serviceTimeoutHooked;
        public boolean webViewPauseHooked;
        public boolean webViewPauseTimersHooked;
        /** 自动解析到的宿主 FGS 类名（{@code autoServiceClass()} 模式）。 */
        public volatile String resolvedServiceClass;
        volatile boolean serviceHooksInstalled;

        public int count() {
            int n = 0;
            if (applicationHooked) n++;
            if (baseApplicationHooked) n++;
            if (activityHooked) n++;
            if (instrumentationResumeHooked) n++;
            if (serviceStartHooked) n++;
            if (serviceDestroyHooked) n++;
            if (serviceTimeoutHooked) n++;
            if (webViewPauseHooked) n++;
            if (webViewPauseTimersHooked) n++;
            return n;
        }
    }

    // ───────────────────────── 公开入口 ─────────────────────────

    /** 指定类名安装（默认开启 WebView 保活拦截）。 */
    public static InstallResult install(XposedModule module, ClassLoader classLoader,
                                        String applicationClassName, String activityClassName,
                                        String serviceClassName) {
        return install(module, classLoader, applicationClassName, activityClassName,
                serviceClassName, new Options());
    }

    public static InstallResult install(XposedModule module, ClassLoader classLoader,
                                        String applicationClassName, String activityClassName,
                                        String serviceClassName, Options options) {
        InstallResult result = new InstallResult();
        if (module == null || classLoader == null) return result;
        if (options == null) options = new Options();

        if (serviceClassName == null || serviceClassName.trim().isEmpty()) {
            try {
                EgkConfig cfg = Egk.config();
                if (cfg != null && !cfg.isAutoService()) {
                    serviceClassName = cfg.getServiceClassName();
                }
            } catch (Throwable t) {
                log("serviceClassName missing: " + t);
            }
        }

        installApplicationHook(module, classLoader, applicationClassName, result);
        installBaseApplicationHook(module, classLoader, result);
        if (activityClassName != null && !activityClassName.trim().isEmpty()) {
            installActivityHook(module, classLoader, activityClassName, result);
        } else {
            installInstrumentationResumeHook(module, classLoader, result);
        }
        if (serviceClassName != null && !serviceClassName.trim().isEmpty()) {
            installServiceHooks(module, classLoader, serviceClassName, result);
        }
        if (options.blockWebViewPause) {
            installWebViewHooks(module, result);
        }
        log("installed hooks=" + result.count() + " service=" + serviceClassName);
        return result;
    }

    /** 通用零配置安装：Base Application + Instrumentation + WebView，服务类名在拿到 Context 后自动解析。 */
    public static InstallResult installUniversal(XposedModule module, ClassLoader classLoader) {
        return installUniversal(module, classLoader, new Options());
    }

    public static InstallResult installUniversal(XposedModule module, ClassLoader classLoader,
                                                 Options options) {
        InstallResult result = new InstallResult();
        if (module == null || classLoader == null) return result;
        if (options == null) options = new Options();

        installBaseApplicationHook(module, classLoader, result);
        installInstrumentationResumeHook(module, classLoader, result);
        // 配置里已显式给出服务类名时立即 Hook；auto 模式等拿到 Context 后在 base hook 里解析再 Hook。
        try {
            EgkConfig cfg = Egk.config();
            if (cfg != null && !cfg.isAutoService()) {
                installServiceHooks(module, classLoader, cfg.getServiceClassName(), result);
            }
        } catch (Throwable t) {
            log("universal pre-hook service skipped: " + t);
        }
        if (options.blockWebViewPause) {
            installWebViewHooks(module, result);
        }
        log("installed universal hooks=" + result.count());
        return result;
    }

    // ───────────────────────── Application ─────────────────────────

    private static void installBaseApplicationHook(final XposedModule module, final ClassLoader cl,
                                                   final InstallResult result) {
        try {
            // 注意：attachBaseContext(Context) 声明在 ContextWrapper 上（Application 只是继承并转调 super），
            // 不能对 Application.class 用 getDeclaredMethod，否则必抛 NoSuchMethodException。
            Method attach = findMethod(Application.class, "attachBaseContext", Context.class);
            if (attach == null) {
                attach = ContextWrapper.class.getDeclaredMethod("attachBaseContext", Context.class);
            }
            module.hook(attach)
                    .setId(ID + "applicationAttachBaseContext")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            Object self = chain.getThisObject();
                            if (self instanceof Application) {
                                Egk.attachContext((Context) self);
                                ensureServiceHooks(module, (Context) self, cl, result);
                            }
                        } catch (Throwable t) {
                            log("Application.attachBaseContext hook error: " + t);
                        }
                        return res;
                    });
            result.baseApplicationHooked = true;
            log("hooked android.app.Application.attachBaseContext (universal)");
        } catch (Throwable t) {
            log("hook Application.attachBaseContext failed: " + t);
        }
    }

    private static void installApplicationHook(XposedModule module, ClassLoader cl,
                                               String className, InstallResult result) {
        if (className == null || className.trim().isEmpty()) return;
        try {
            Class<?> appCls = Class.forName(className, false, cl);
            Method onCreate = findMethod(appCls, "onCreate");
            if (onCreate == null) {
                log("Application.onCreate not found: " + className);
                return;
            }
            module.hook(onCreate)
                    .setId(ID + "appOnCreate")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            Object self = chain.getThisObject();
                            if (self instanceof Context) {
                                Egk.attachContext((Context) self);
                                ensureServiceHooks(module, (Context) self, cl, result);
                            }
                        } catch (Throwable t) {
                            log("Application.onCreate hook error: " + t);
                        }
                        return res;
                    });
            result.applicationHooked = true;
            log("hooked " + className + ".onCreate");
        } catch (Throwable t) {
            log("hook Application failed: " + t);
        }
    }

    // ───────────────────────── Activity / Instrumentation ─────────────────────────

    private static void onHostActivityResumed(Activity activity) {
        try {
            if (Egk.config() != null) {
                Egk.onForegroundActivity(activity, Egk.isEnabled());
            } else {
                // 配置尚未就绪：只记录前台 Context，避免用默认值误拉起。
                Egk.noteActivityContext(activity);
            }
        } catch (Throwable t) {
            log("onHostActivityResumed error: " + t);
        }
    }

    private static void installActivityHook(final XposedModule module, final ClassLoader cl,
                                            String className, final InstallResult result) {
        if (className == null || className.trim().isEmpty()) return;
        try {
            Class<?> activityCls = Class.forName(className, false, cl);
            Method onResume = findMethod(activityCls, "onResume");
            if (onResume == null) {
                log("Activity.onResume not found: " + className);
                return;
            }
            module.hook(onResume)
                    .setId(ID + "activityResume")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            Object self = chain.getThisObject();
                            if (self instanceof Activity) {
                                onHostActivityResumed((Activity) self);
                                ensureServiceHooks(module, (Activity) self, cl, result);
                            }
                        } catch (Throwable t) {
                            log("Activity.onResume hook error: " + t);
                        }
                        return res;
                    });
            result.activityHooked = true;
            log("hooked " + className + ".onResume");
        } catch (Throwable t) {
            log("hook Activity failed: " + t);
        }
    }

    /** 通用 Activity 回前台 Hook：框架对每个 Activity 都会走 Instrumentation.callActivityOnResume。 */
    private static void installInstrumentationResumeHook(final XposedModule module, final ClassLoader cl,
                                                         final InstallResult result) {
        try {
            Method m = Instrumentation.class.getDeclaredMethod("callActivityOnResume", Activity.class);
            module.hook(m)
                    .setId(ID + "instrumentationCallActivityOnResume")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            Object act = chain.getArg(0);
                            if (act instanceof Activity) {
                                onHostActivityResumed((Activity) act);
                                ensureServiceHooks(module, (Activity) act, cl, result);
                            }
                        } catch (Throwable t) {
                            log("Instrumentation.callActivityOnResume hook error: " + t);
                        }
                        return res;
                    });
            result.instrumentationResumeHooked = true;
            log("hooked Instrumentation.callActivityOnResume (universal)");
        } catch (Throwable t) {
            log("hook Instrumentation.callActivityOnResume failed: " + t);
        }
    }

    // ───────────────────────── WebView 后台保活 ─────────────────────────

    /**
     * 保活开启时拦截 WebView.onPause() 与 WebView.pauseTimers()。
     * WPS 笔记退后台/息屏时会暂停 WebView 与 JS 定时器，依赖 WebView 回调的异步任务会一直悬空；
     * 拦截后保持 JS 定时器与回调队列运转，保活关闭时原样放行。
     */
    private static void installWebViewHooks(XposedModule module, InstallResult result) {
        try {
            Method onPause = WebView.class.getDeclaredMethod("onPause");
            module.hook(onPause)
                    .setId(ID + "webViewOnPause")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        if (Egk.isEnabled()) {
                            if (!sWebViewPauseLogged) {
                                sWebViewPauseLogged = true;
                                log("blocked WebView.onPause (EGK keepalive)");
                            }
                            return null;
                        }
                        return chain.proceed();
                    });
            result.webViewPauseHooked = true;
            log("hooked WebView.onPause (background keepalive)");
        } catch (Throwable t) {
            log("hook WebView.onPause failed: " + t);
        }

        try {
            Method pauseTimers = WebView.class.getDeclaredMethod("pauseTimers");
            module.hook(pauseTimers)
                    .setId(ID + "webViewPauseTimers")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        if (Egk.isEnabled()) {
                            if (!sWebViewTimersLogged) {
                                sWebViewTimersLogged = true;
                                log("blocked WebView.pauseTimers (EGK keepalive)");
                            }
                            return null;
                        }
                        return chain.proceed();
                    });
            result.webViewPauseTimersHooked = true;
            log("hooked WebView.pauseTimers (background keepalive)");
        } catch (Throwable t) {
            log("hook WebView.pauseTimers failed: " + t);
        }
    }

    // ───────────────────────── Service ─────────────────────────

    /** 拿到 Context 后解析最终服务类名并安装服务 Hook（auto 模式在此时才确定宿主服务类）。 */
    private static synchronized void ensureServiceHooks(XposedModule module, Context ctx,
                                                        ClassLoader fallbackCl, InstallResult result) {
        if (result == null || result.serviceHooksInstalled) return;
        try {
            String svc = Egk.resolveServiceClassName(ctx);
            if (svc == null || svc.trim().isEmpty()) return;
            result.resolvedServiceClass = svc;
            ClassLoader ctxCl = ctx.getClassLoader();
            ClassLoader first = ctxCl != null ? ctxCl : fallbackCl;
            installServiceHooks(module, first, svc, result);
            // 服务类在其它 ClassLoader（插件 / 多 dex）时回退到模块传入的宿主 ClassLoader 再试一次；
            // 已成功 hook 的方法由 result 布尔位跳过，不会重复 hook。
            if (!result.serviceHooksInstalled && fallbackCl != null && fallbackCl != first) {
                installServiceHooks(module, fallbackCl, svc, result);
            }
        } catch (Throwable t) {
            log("ensureServiceHooks failed: " + t);
        }
    }

    private static void installServiceHooks(XposedModule module, ClassLoader cl,
                                            String className, InstallResult result) {
        if (className == null || className.trim().isEmpty()) return;
        try {
            Class<?> svc = Class.forName(className, false, cl);

            Method onStart = findMethod(svc, "onStartCommand", Intent.class, int.class, int.class);
            if (onStart != null && !result.serviceStartHooked) {
                module.hook(onStart)
                        .setId(ID + "serviceOnStart")
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object self = chain.getThisObject();
                            // findMethod 可能命中父类 Service 的实现；必须校验实例类名，避免误接管宿主其它 Service。
                            if (!(self instanceof Service)
                                    || !className.equals(self.getClass().getName())) {
                                return chain.proceed();
                            }
                            Object arg = chain.getArg(0);
                            boolean ours = (arg instanceof Intent && Egk.isOurAction((Intent) arg))
                                    || (arg == null && Egk.isEnabled());
                            if (ours) {
                                return Egk.handleStartCommand((Service) self, (Intent) arg);
                            }
                            return chain.proceed();
                        });
                result.serviceStartHooked = true;
                log("hooked " + className + ".onStartCommand");
            } else if (!result.serviceStartHooked) {
                log("onStartCommand not found: " + className);
            }

            Method onDestroy = findMethod(svc, "onDestroy");
            if (onDestroy != null && !result.serviceDestroyHooked) {
                module.hook(onDestroy)
                        .setId(ID + "serviceOnDestroy")
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object self = chain.getThisObject();
                            if (self instanceof Service
                                    && Egk.isOurService((Service) self)) {
                                Egk.handleServiceDestroyed((Service) self);
                            }
                            // 保留宿主 Service 原始 onDestroy，避免跳过其资源清理逻辑。
                            return chain.proceed();
                        });
                result.serviceDestroyHooked = true;
                log("hooked " + className + ".onDestroy");
            } else if (!result.serviceDestroyHooked) {
                log("onDestroy not found: " + className);
            }

            Method onTimeout = findMethod(svc, "onTimeout", int.class, int.class);
            if (onTimeout != null && !result.serviceTimeoutHooked) {
                module.hook(onTimeout)
                        .setId(ID + "serviceOnTimeout")
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object self = chain.getThisObject();
                            if (self instanceof Service
                                    && Egk.isOurService((Service) self)) {
                                Egk.handleServiceTimeout((Service) self);
                            }
                            // 保留宿主 Service 原始 onTimeout，避免跳过其超时清理逻辑。
                            return chain.proceed();
                        });
                result.serviceTimeoutHooked = true;
                log("hooked " + className + ".onTimeout");
            } else if (!result.serviceTimeoutHooked) {
                log("onTimeout not found: " + className);
            }
            if (result.serviceStartHooked || result.serviceDestroyHooked || result.serviceTimeoutHooked) {
                result.serviceHooksInstalled = true;
            }
        } catch (Throwable t) {
            log("hook service failed: " + t);
        }
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        Class<?> c = cls;
        while (c != null) {
            try {
                return c.getDeclaredMethod(name, params);
            } catch (NoSuchMethodException ignored) {
                c = c.getSuperclass();
            }
        }
        return null;
    }

    private static void log(String msg) {
        try {
            Log.i(TAG, msg);
        } catch (Throwable ignored) {
        }
    }
}