package io.github.elegantgeek.egk;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;

/**
 * EGK 进程外看门狗：即使宿主进程被系统回收 / 用户一键清理，也能把保活重新拉起来。
 *
 * <ul>
 *   <li><b>AlarmManager 心跳</b>（SDK / LSPosed 双模式通用）：用
 *       {@link PendingIntent#getForegroundService} 指向保活前台服务，闹钟到点时由系统直接拉起
 *       FGS 并隐式创建进程；优先 {@code setExactAndAllowWhileIdle}（有精确闹钟权限时），
 *       否则回退 {@code setAndAllowWhileIdle}（Doze 下也可触发）。</li>
 *   <li><b>JobScheduler 持久任务</b>（仅 SDK 内置服务模式，JobService 需声明在宿主 Manifest，AAR 已自动合并）：
 *       周期执行，{@code setPersisted(true)} 跨重启保留，同样负责重新拉起保活。</li>
 * </ul>
 * 所有系统调用都做异常兜底；权限不足时只记录日志，不影响其它保活层。
 */
final class EgkWatchdog {
    private static final int ALARM_REQUEST_CODE = 0x45474B; // "EGK"
    private static final int JOB_ID = 0x45474B;
    private static final long MIN_JOB_INTERVAL_MS = 15L * 60L * 1000L; // JobScheduler 周期下限
    private static volatile boolean sAlarmArmed;
    private static volatile String sArmedServiceClass;

    private EgkWatchdog() {
    }

    static void arm(Context ctx) {
        EgkConfig cfg = Egk.config();
        if (ctx == null || cfg == null || !cfg.isWatchdogEnabled()) return;
        Context app = ctx.getApplicationContext();
        if (app == null) app = ctx;
        String svc = EgkController.resolveServiceClassName(app, cfg);
        if (svc == null) {
            Egk.log("egk watchdog arm skipped: no service class resolved");
            return;
        }
        long interval = cfg.getWatchdogIntervalMs();
        armAlarm(app, cfg, svc, interval);
        if (cfg.isJobWatchdogEnabled() && EgkKeepAliveService.class.getName().equals(svc)) {
            armJob(app, interval);
        }
    }

    private static void armAlarm(Context app, EgkConfig cfg, String serviceClass, long interval) {
        try {
            Intent i = new Intent(Egk.ACTION_WATCHDOG);
            i.setClassName(app.getPackageName(), serviceClass);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getForegroundService(app, ALARM_REQUEST_CODE, i, flags);
            AlarmManager am = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            long triggerAt = SystemClock.elapsedRealtime() + interval;
            boolean exact = Build.VERSION.SDK_INT < 31;
            if (Build.VERSION.SDK_INT >= 31) {
                try {
                    exact = am.canScheduleExactAlarms();
                } catch (Throwable ignored) {
                    exact = false;
                }
            }
            if (exact) {
                am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi);
            }
            sAlarmArmed = true;
            sArmedServiceClass = serviceClass;
            Egk.log("egk watchdog alarm armed interval=" + interval + " exact=" + exact);
        } catch (Throwable t) {
            sAlarmArmed = false;
            Egk.log("egk watchdog alarm arm failed", t);
        }
    }

    private static void armJob(Context app, long interval) {
        try {
            JobScheduler js = (JobScheduler) app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;
            long period = Math.max(interval, MIN_JOB_INTERVAL_MS);
            JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(app, EgkWatchdogJobService.class))
                    .setPeriodic(period)
                    .setPersisted(true)
                    .build();
            int res = js.schedule(job);
            Egk.log("egk watchdog job scheduled period=" + period + " result=" + res);
        } catch (Throwable t) {
            Egk.log("egk watchdog job schedule failed", t);
        }
    }

    static void disarm(Context ctx) {
        EgkConfig cfg = Egk.config();
        Context app = ctx != null ? ctx.getApplicationContext() : null;
        if (app == null) app = ctx;
        String svc = cfg == null ? null : EgkController.resolveServiceClassName(app, cfg);
        if (svc == null) svc = sArmedServiceClass;
        if (app != null) {
            if (svc != null) try {
                Intent i = new Intent(Egk.ACTION_WATCHDOG);
                i.setClassName(app.getPackageName(), svc);
                int flags = PendingIntent.FLAG_NO_CREATE;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
                PendingIntent pi = PendingIntent.getForegroundService(app, ALARM_REQUEST_CODE, i, flags);
                if (pi != null) {
                    AlarmManager am = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
                    if (am != null) am.cancel(pi);
                    pi.cancel();
                }
            } catch (Throwable t) {
                Egk.log("egk watchdog alarm cancel failed", t);
            }
            try {
                JobScheduler js = (JobScheduler) app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
                if (js != null) js.cancel(JOB_ID);
            } catch (Throwable t) {
                Egk.log("egk watchdog job cancel failed", t);
            }
        }
        sAlarmArmed = false;
        sArmedServiceClass = null;
    }

    /** 当前进程内看门狗是否已布防（仅用于诊断；进程被拉起后会重新置位）。 */
    static boolean isArmed() {
        return sAlarmArmed;
    }
}