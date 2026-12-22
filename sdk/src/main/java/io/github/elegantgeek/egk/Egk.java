package io.github.elegantgeek.egk;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * EGK（Elegant Geek Keep）统一门面：纯通知驱动的通用 Android 后台保活 SDK。
 *
 * 两种接入方式：
 * 1) 纯 SDK / 零 Hook（普通 App）：{@code new EgkConfig.Builder().useBuiltInService()...}
 *    + {@link #init(Context, EgkConfig)}，宿主只调 {@link #setEnabled(boolean)} / {@link #onForegroundActivity}；
 * 2) LSPosed（libxposed API 102）：配置宿主已有前台服务类名或 autoServiceClass()，再用
 *    {@code io.github.elegantgeek.egk.xposed.EgkXposed} 接生命周期 Hook。
 *
 * EGK 3.x 默认不使用音频、WakeLock、WifiLock；靠前台服务常驻通知 + 通知补发 + 重启看门狗保活。
 */
public final class Egk {
    /** 当前 EGK 版本号（构建时由 version.properties 注入）。 */
    public static final String VERSION = EgkBuildInfo.VERSION_NAME;

    /** 看门狗（AlarmManager / JobScheduler）拉起保活前台服务时使用的 action。 */
    public static final String ACTION_WATCHDOG = "io.github.elegantgeek.egk.action.WATCHDOG";

    /** 状态变化监听（回调在主线程；可通过 {@link Egk#diagnostics()} 读取完整快照）。 */
    public interface Listener {
        void onStateChanged(EgkDiagnostics diagnostics);
    }

    private static final Object CONFIG_LOCK = new Object();
    private static final CopyOnWriteArrayList<Listener> sListeners = new CopyOnWriteArrayList<Listener>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static volatile EgkConfig sConfig;
    private static volatile Context sAppContext;
    private static BroadcastReceiver sStopReceiver;
    private static Context sStopReceiverContext;
    private static String sStopReceiverAction;
    private static BroadcastReceiver sScreenReceiver;
    private static Context sScreenReceiverContext;

    private Egk() {
    }

    // ───────────────────────── 初始化 ─────────────────────────

    /** 仅设置配置（Application 尚未拿到 Context 时可用，随后调用 {@link #attachContext(Context)}）。 */
    public static void init(EgkConfig config) {
        if (config == null) throw new IllegalArgumentException("config == null");
        synchronized (CONFIG_LOCK) {
            sConfig = config;
            EgkController.resetForConfig(config);
        }
        if (sAppContext != null) {
            registerStopReceiver(sAppContext);
            registerScreenReceiver(sAppContext);
        }
        notifyStateChanged();
    }

    /** 设置配置并绑定宿主 Application Context（注册通知「停止保活」与屏幕状态接收器）。 */
    public static void init(Context context, EgkConfig config) {
        init(config);
        attachContext(context);
    }

    /** 绑定/更新宿主 Application Context；幂等。 */
    public static void attachContext(Context context) {
        if (context == null) return;
        Context app;
        try {
            app = context.getApplicationContext();
        } catch (Throwable t) {
            app = null;
        }
        sAppContext = app != null ? app : context;
        EgkController.noteActivityContext(sAppContext);
        registerStopReceiver(sAppContext);
        registerScreenReceiver(sAppContext);
        notifyStateChanged();
    }

    private static void registerStopReceiver(Context ctx) {
        EgkConfig cfg = sConfig;
        if (ctx == null || cfg == null) return;
        final String action = stopBroadcastAction(ctx);
        synchronized (CONFIG_LOCK) {
            if (sStopReceiver != null && sStopReceiverContext == ctx
                    && action.equals(sStopReceiverAction)) {
                return;
            }
            if (sStopReceiver != null) {
                try {
                    sStopReceiverContext.unregisterReceiver(sStopReceiver);
                } catch (Throwable ignored) {
                }
                sStopReceiver = null;
                sStopReceiverContext = null;
                sStopReceiverAction = null;
            }
            try {
                BroadcastReceiver r = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        if (intent == null) return;
                        EgkConfig current = sConfig;
                        if (current == null) return;
                        String expected = stopBroadcastAction(context);
                        if (!expected.equals(intent.getAction())) return;
                        synchronized (CONFIG_LOCK) {
                            current.getEnabledController().setEnabled(false);
                            EgkController.onPrefsChanged(false);
                            EgkController.refreshNotification();
                            EgkConfig.EnabledCallback cb = current.getEnabledCallback();
                            if (cb != null) {
                                try {
                                    cb.onChanged(false);
                                } catch (Throwable t) {
                                    Egk.log("egk enabledCallback failed", t);
                                }
                            }
                        }
                        Egk.log("stop from notification applied");
                        notifyStateChanged();
                    }
                };
                IntentFilter f = new IntentFilter(action);
                if (Build.VERSION.SDK_INT >= 33) {
                    ctx.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED);
                } else {
                    ctx.registerReceiver(r, f);
                }
                sStopReceiver = r;
                sStopReceiverContext = ctx;
                sStopReceiverAction = action;
            } catch (Throwable t) {
                sStopReceiver = null;
                sStopReceiverContext = null;
                sStopReceiverAction = null;
                Egk.log("egk registerStopReceiver failed", t);
            }
        }
    }

    private static void registerScreenReceiver(Context ctx) {
        if (ctx == null) return;
        synchronized (CONFIG_LOCK) {
            if (sScreenReceiver != null && sScreenReceiverContext == ctx) {
                EgkController.setScreenReceiverRegistered(true);
                return;
            }
            if (sScreenReceiver != null) {
                try {
                    sScreenReceiverContext.unregisterReceiver(sScreenReceiver);
                } catch (Throwable ignored) {
                }
                sScreenReceiver = null;
                sScreenReceiverContext = null;
            }
            try {
                BroadcastReceiver r = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        if (intent == null || intent.getAction() == null) return;
                        if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                            EgkController.onScreenStateChanged(true);
                        } else if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                            EgkController.onScreenStateChanged(false);
                        }
                    }
                };
                IntentFilter f = new IntentFilter();
                f.addAction(Intent.ACTION_SCREEN_ON);
                f.addAction(Intent.ACTION_SCREEN_OFF);
                if (Build.VERSION.SDK_INT >= 33) {
                    // 系统受保护广播，仅系统可发送；用 EXPORTED 保证不同 ROM 都能送达。
                    ctx.registerReceiver(r, f, Context.RECEIVER_EXPORTED);
                } else {
                    ctx.registerReceiver(r, f);
                }
                sScreenReceiver = r;
                sScreenReceiverContext = ctx;
                EgkController.setScreenReceiverRegistered(true);
            } catch (Throwable t) {
                sScreenReceiver = null;
                sScreenReceiverContext = null;
                EgkController.setScreenReceiverRegistered(false);
                Egk.log("egk registerScreenReceiver failed", t);
            }
        }
    }

    /** 解析通知停止按钮使用的广播 action（默认按宿主包名生成）。 */
    static String stopBroadcastAction(Context ctx) {
        EgkConfig cfg = sConfig;
        if (cfg != null) {
            String explicit = cfg.getStopBroadcastAction();
            if (explicit != null && !explicit.isEmpty()) return explicit;
        }
        String pkg = ctx != null ? ctx.getPackageName() : "android";
        return pkg + ".action.EGK_STOP_FROM_NOTIFICATION";
    }

    // ───────────────────────── 配置与状态 ─────────────────────────

    public static EgkConfig config() {
        return sConfig;
    }

    static EgkConfig requireConfig() {
        EgkConfig cfg = sConfig;
        if (cfg == null) throw new IllegalStateException("Egk.init(config) must be called first");
        return cfg;
    }

    /** 已绑定宿主 Application Context；未绑定时返回 null。 */
    public static Context getHostContext() {
        return sAppContext;
    }

    /** 宿主当前开关状态（读取 {@link EgkConfig#getEnabledController()}）。 */
    public static boolean isEnabled() {
        EgkConfig cfg = sConfig;
        return cfg != null && cfg.getEnabledController().isEnabled();
    }

    /** 更新宿主开关状态，并立即按开关同步保活（等价于原 onPrefsChanged + refreshNotification）。 */
    public static void setEnabled(boolean enabled) {
        EgkConfig cfg = requireConfig();
        cfg.getEnabledController().setEnabled(enabled);
        onEnabledChanged(enabled);
    }

    /** 宿主持久化开关后调用：同步保活启停并刷新通知。 */
    public static void onEnabledChanged(boolean enabled) {
        EgkController.onPrefsChanged(enabled);
        EgkController.refreshNotification();
        notifyStateChanged();
    }

    /** 宿主页面回到前台时按开关拉起/关闭（纯 SDK 模式在 Activity.onResume 调用即可）。 */
    public static void onForegroundActivity(Context context, boolean enabled) {
        EgkController.onForegroundActivity(context, enabled);
    }

    public static void start(Context context) {
        requireConfig();
        EgkController.start(context);
    }

    public static void stop(Context context) {
        EgkController.stop(context);
    }

    /** 只记录一个 Context（配置尚未就绪时避免误启动）。 */
    public static void noteActivityContext(Context context) {
        EgkController.noteActivityContext(context);
    }

    /** 按固定模板刷新保活通知（项目名 服务 / 后台保活运行中 / 停止保活）。 */
    public static void refreshNotification() {
        EgkController.refreshNotification();
    }

    /** 是否已发起保活（前台服务启动请求已发出）。 */
    public static boolean isRequested() {
        return EgkController.isRequested();
    }

    /** 前台服务是否处于保活请求状态。 */
    public static boolean isActive() {
        return EgkController.isActive();
    }

    public static boolean isNotificationOurs() {
        return EgkController.isOurNotification();
    }

    /** 彻底停止（停止保活请求 + 通知 + 看门狗）；不修改宿主开关状态。 */
    public static void shutdown(Context context) {
        EgkController.stop(context);
    }

    /** 当前状态快照（供 UI、日志或问题排查）。 */
    public static EgkDiagnostics diagnostics() {
        EgkConfig cfg = sConfig;
        Context ctx = EgkController.currentContext();
        return new EgkDiagnostics(
                VERSION,
                cfg != null && cfg.getEnabledController().isEnabled(),
                EgkController.isRequested(),
                EgkController.isActive(),
                EgkController.isServiceBound(),
                EgkController.isOurNotification(),
                EgkDiagnostics.areNotificationsEnabled(ctx),
                EgkDiagnostics.isIgnoringBatteryOptimizations(ctx),
                EgkDiagnostics.isBackgroundRestricted(ctx),
                EgkWatchdog.isArmed(),
                EgkController.isScreenInteractiveNow());
    }

    /**
     * 解析实际接管的前台服务类名（供 LSPosed 适配层在拿到 Context 后安装服务 Hook）。
     * 显式配置直接返回；{@code autoServiceClass()} 时自动从宿主 Manifest 挑选并缓存。
     */
    public static String resolveServiceClassName(Context context) {
        EgkConfig cfg = sConfig;
        if (cfg == null) return null;
        Context ctx = context != null ? context : currentContext();
        return EgkController.resolveServiceClassName(ctx, cfg);
    }

    /**
     * WebView 是否应保持运行（不调用 onPause / pauseTimers）。
     *
     * LSPosed 模式下 {@code EgkXposed} 已自动拦截 {@code WebView.onPause()} 与
     * {@code WebView.pauseTimers()}；纯 SDK 模式没有 Hook 能力，宿主应在自己的
     * WebView 暂停逻辑里判断本方法：返回 true 时跳过 onPause()/pauseTimers()，
     * 避免退后台/息屏后 JS 定时器与异步回调被冻结。
     */
    public static boolean shouldBlockWebViewPause() {
        return isEnabled();
    }

    /** ColorOS 优先的 3 步系统设置引导：电池后台行为、自启动、最近任务加锁。 */
    public static List<EgkPowerGuide.Step> powerGuideSteps() {
        return EgkPowerGuide.steps();
    }

    /** 打开某一步系统引导；返回 false 时由宿主直接展示 {@link EgkPowerGuide.Step#path}。 */
    public static boolean openPowerGuideStep(Context context, int step) {
        return EgkPowerGuide.openStep(context, step);
    }

    /** 通知权限 + 通知通道是否可用。 */
    public static boolean areNotificationsEnabled(Context context) {
        return EgkDiagnostics.areNotificationsEnabled(context != null ? context : currentContext());
    }

    /** 是否已忽略电池优化（给用户排障提示用，不作为保活依赖）。 */
    public static boolean isIgnoringBatteryOptimizations(Context context) {
        return EgkDiagnostics.isIgnoringBatteryOptimizations(context != null ? context : currentContext());
    }

    private static Context currentContext() {
        Context ctx = sAppContext;
        return ctx != null ? ctx : EgkController.currentContext();
    }

    /** 注册状态监听（主线程回调）。 */
    public static void addListener(Listener listener) {
        if (listener != null) sListeners.addIfAbsent(listener);
    }

    public static void removeListener(Listener listener) {
        if (listener != null) sListeners.remove(listener);
    }

    static void notifyStateChanged() {
        if (sListeners.isEmpty()) return;
        final EgkDiagnostics snapshot = diagnostics();
        Runnable r = new Runnable() {
            @Override
            public void run() {
                for (Listener l : sListeners) {
                    try {
                        l.onStateChanged(snapshot);
                    } catch (Throwable t) {
                        log("egk listener failed", t);
                    }
                }
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
        } else {
            MAIN.post(r);
        }
    }

    // ───────────────────────── 服务 Hook 入口 ─────────────────────────

    public static boolean isOurAction(Intent intent) {
        return EgkController.isOurAction(intent);
    }

    public static boolean isOurService(Service service) {
        return EgkController.isOurService(service);
    }

    public static int handleStartCommand(Service service, Intent intent) {
        return EgkController.onStartCommand(service, intent);
    }

    public static void handleServiceDestroyed(Service service) {
        EgkController.onDestroyHook(service);
    }

    /**
     * Xposed 模式：Android 15+ 前台服务超时回调。主动 stopSelf；onDestroy Hook 会跳过立即重启，
     * 交由看门狗 / 下次回前台恢复，避免配额耗尽后的紧循环。
     */
    public static void handleServiceTimeout(Service service) {
        log("egk Xposed onTimeout intercepted -> stopSelf for auto-restart");
        EgkController.onTimeout(service, 0, 0);
    }

    // ───────────────────────── 日志 ─────────────────────────

    static void log(String msg) {
        EgkConfig cfg = sConfig;
        (cfg != null ? cfg.getLog() : EgkLog.DEFAULT).info(msg);
    }

    static void log(String msg, Throwable t) {
        EgkConfig cfg = sConfig;
        (cfg != null ? cfg.getLog() : EgkLog.DEFAULT).info(msg, t);
    }
}