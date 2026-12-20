package io.github.elegantgeek.egk;

import android.app.ActivityManager;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;
import android.os.PowerManager;

/**
 * EGK 运行状态快照（供 UI 调试、日志与 {@link Egk.Listener} 回调使用）。
 */
public final class EgkDiagnostics {
    public final String version;
    public final boolean enabled;
    public final boolean requested;
    public final boolean active;
    public final boolean serviceBound;
    public final boolean notificationOurs;
    public final boolean notificationsEnabled;
    public final boolean batteryOptimizationIgnored;
    public final boolean backgroundRestricted;
    public final boolean watchdogArmed;
    public final boolean screenInteractive;

    EgkDiagnostics(String version, boolean enabled, boolean requested, boolean active,
                   boolean serviceBound, boolean notificationOurs,
                   boolean notificationsEnabled, boolean batteryOptimizationIgnored,
                   boolean backgroundRestricted, boolean watchdogArmed,
                   boolean screenInteractive) {
        this.version = version;
        this.enabled = enabled;
        this.requested = requested;
        this.active = active;
        this.serviceBound = serviceBound;
        this.notificationOurs = notificationOurs;
        this.notificationsEnabled = notificationsEnabled;
        this.batteryOptimizationIgnored = batteryOptimizationIgnored;
        this.backgroundRestricted = backgroundRestricted;
        this.watchdogArmed = watchdogArmed;
        this.screenInteractive = screenInteractive;
    }

    /** 是否已申请忽略电池优化（帮助排查 ColorOS 等系统后台限制，不是保活必需条件）。 */
    public static boolean isIgnoringBatteryOptimizations(Context ctx) {
        if (ctx == null) return false;
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            if (pm == null) return false;
            return Build.VERSION.SDK_INT >= 23 && pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    /** Android 9+ 系统是否限制了该应用的后台行为。 */
    public static boolean isBackgroundRestricted(Context ctx) {
        if (ctx == null) return false;
        try {
            if (Build.VERSION.SDK_INT < 28) return false;
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            return am != null && am.isBackgroundRestricted();
        } catch (Throwable t) {
            return false;
        }
    }

    /** 通知总开关 + 通道是否可用。 */
    public static boolean areNotificationsEnabled(Context ctx) {
        if (ctx == null) return false;
        try {
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return false;
            if (!nm.areNotificationsEnabled()) return false;
            EgkConfig cfg = Egk.config();
            if (cfg != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                android.app.NotificationChannel ch = nm.getNotificationChannel(cfg.getChannelId());
                if (ch != null && ch.getImportance() == NotificationManager.IMPORTANCE_NONE) {
                    return false;
                }
            }
            return true;
        } catch (Throwable t) {
            // 与 EgkController 的判定保持一致：异常时按「可用」处理，避免误报与通知监控退避。
            return true;
        }
    }

    @Override
    public String toString() {
        return "EgkDiagnostics{version=" + version
                + ", enabled=" + enabled
                + ", requested=" + requested
                + ", active=" + active
                + ", serviceBound=" + serviceBound
                + ", notificationOurs=" + notificationOurs
                + ", notificationsEnabled=" + notificationsEnabled
                + ", batteryOptimizationIgnored=" + batteryOptimizationIgnored
                + ", backgroundRestricted=" + backgroundRestricted
                + ", watchdogArmed=" + watchdogArmed
                + ", screenInteractive=" + screenInteractive + '}';
    }
}