package io.github.elegantgeek.egk.sample;

import android.app.Activity;
import android.app.Application;
import android.util.Log;

import io.github.elegantgeek.egk.Egk;
import io.github.elegantgeek.egk.EgkConfig;

/**
 * 纯 SDK（零 Hook）接入示例：普通 Android App 集成 AAR 即可使用，不需要 Root / LSPosed。
 *
 * 宿主 Manifest 需自行申请（AAR 已自动合并以下声明，仅用 jar 时需手动加）：
 *   FOREGROUND_SERVICE、FOREGROUND_SERVICE_DATA_SYNC、FOREGROUND_SERVICE_SPECIAL_USE、
 *   POST_NOTIFICATIONS（Android 13+ 运行时权限）、RECEIVE_BOOT_COMPLETED
 * 内置服务 EgkKeepAliveService / 看门狗 EgkWatchdogJobService / EgkBootReceiver 由 AAR Manifest 自动合并注册。
 */
public final class EmbeddedSample {
    private static final String TAG = "EGK-DEMO";

    private EmbeddedSample() {
    }

    /** 必须在 Application.onCreate() 调用（开机恢复 / JobScheduler 持久任务都依赖这里的初始化）。 */
    public static void init(Application app) {
        Egk.addListener(diagnostics -> Log.i(TAG, "state: " + diagnostics));

        EgkConfig config = new EgkConfig.Builder()
                .useBuiltInService()                       // 使用内置 EgkKeepAliveService，无需 Hook
                // 默认自动：内置服务用 specialUse（Android 14+ 本地常驻服务，无 dataSync 6h 超时）
                // 也可显式指定 foregroundServiceType(EgkConfig.FGS_TYPE_DATA_SYNC)
                .watchdogEnabled(true)                     // Alarm 心跳 + JobScheduler 持久任务 + 开机恢复
                .watchdogIntervalMs(15L * 60L * 1000L)
                .channelId("egk_demo_keepalive")
                .channelName("EGK 保活")
                .channelDescription("EGK 后台保活通知")
                .notificationTitle("EGK 运行中")
                .notificationActionLabel("停止服务")
                .contentProvider(ctx -> "点按打开示例 App")
                .contentIntent(ctx -> ctx.getPackageManager()
                        .getLaunchIntentForPackage(ctx.getPackageName()))
                .enabledController(new EgkConfig.InMemoryEnabledController(false))
                .enabledCallback(enabled -> Log.i(TAG, "host enabled=" + enabled))
                .build();

        Egk.init(app, config);
    }

    /** 用户打开 App 时（Activity.onResume）调用；关闭时 Activity.onPause 可视业务决定是否关闭。 */
    public static void onHostForeground(Activity activity) {
        Egk.onForegroundActivity(activity, Egk.isEnabled());
    }

    /** 系统设置引导：0 电池后台行为 / 1 自启动 / 2 最近任务加锁（展示 Egk.powerGuideSteps()）。 */
    public static void openPowerGuide(Activity activity, int step) {
        if (!Egk.openPowerGuideStep(activity, step)) {
            Log.i(TAG, "请按引导手动设置：" + Egk.powerGuideSteps().get(step).path);
        }
    }

    /**
     * 纯 SDK 模式下宿主自己的 WebView 暂停入口：
     * 保活开启时跳过 webView.onPause()/pauseTimers()，避免后台 JS 定时器与异步回调被冻结
     * （LSPosed 模式下由 EgkXposed 自动拦截，无需调用本方法）。
     */
    public static void pauseWebViewIfAllowed(android.webkit.WebView webView) {
        if (webView != null && !Egk.shouldBlockWebViewPause()) {
            webView.onPause();
            webView.pauseTimers();
        }
    }

    /** 打开 / 关闭保活开关。 */
    public static void setEnabled(boolean enabled) {
        Egk.setEnabled(enabled);
    }

    /** 排障：把状态快照打到日志（含通知、看门狗、屏幕状态等）。 */
    public static void logDiagnostics() {
        Log.i(TAG, String.valueOf(Egk.diagnostics()));
    }
}