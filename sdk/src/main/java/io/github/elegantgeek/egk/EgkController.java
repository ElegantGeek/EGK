package io.github.elegantgeek.egk;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.service.notification.StatusBarNotification;

import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 后台保活控制器：纯通知驱动，不使用音频 / WakeLock / WifiLock。
 *
 * 1) 复用宿主已声明的前台服务组件（{@link EgkConfig#getServiceClassName()}）或内置
 *    {@link EgkKeepAliveService}，用常驻通知维持前台上报；
 * 2) 屏幕亮着时按 {@code notifyCheckIntervalMs}（默认 2s）检查通知，被划掉立即重发；
 *    屏幕熄灭时暂停轮询，亮屏后立刻补查一次，节省电量；
 * 3) 通知总开关关闭或通道被关闭时按指数退避（2s → 4s → … → 60s）重试；
 * 4) 服务被系统销毁后若开关仍开启：按指数退避（默认 800ms 起、最多 5 次）重新拉起；
 * 5) 显式 stop() / ACTION_STOP 会置停止标记，保证 onDestroy 不再自动复活；
 * 6) 通知带纯文字「停止服务」按钮，点击后发广播通知宿主关闭开关。
 */
final class EgkController {
    private static final long DEFAULT_NOTIFY_CHECK_INTERVAL_MS = 2000L;
    private static final long DEFAULT_NOTIFY_BACKOFF_MAX_MS = 60000L;
    private static final int DEFAULT_DESTROY_RESTART_MAX_ATTEMPTS = 5;
    private static final long DEFAULT_DESTROY_RESTART_BASE_DELAY_MS = 800L;
    private static final long DEFAULT_DESTROY_RESTART_MAX_DELAY_MS = 60000L;
    private static final long SCREEN_OFF_FALLBACK_CHECK_MS = 30000L;

    private static volatile boolean sRequested;
    private static volatile boolean sOurNotification;
    private static volatile boolean sStopping;
    private static volatile boolean sTimedOut;
    private static volatile boolean sScreenReceiverRegistered;
    private static volatile WeakReference<Context> sLastContext = new WeakReference<Context>(null);
    private static volatile WeakReference<Service> sService = new WeakReference<Service>(null);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean sMonitorScheduled;
    private static EgkBackoff sMonitorBackoff =
            new EgkBackoff(DEFAULT_NOTIFY_CHECK_INTERVAL_MS, DEFAULT_NOTIFY_BACKOFF_MAX_MS);
    private static boolean sNotifyBlockedLogged;
    private static int sDestroyRestartAttempts;
    private static EgkBackoff sDestroyRestartBackoff =
            new EgkBackoff(DEFAULT_DESTROY_RESTART_BASE_DELAY_MS, DEFAULT_DESTROY_RESTART_MAX_DELAY_MS);
    private static volatile String sAutoResolvedService;
    private static Runnable sDestroyRestartTask;
    /** 启停操作序号：所有入口都投递到主线程，只允许最新一次操作生效，避免过期任务反跳。 */
    private static final AtomicLong sOperationSeq = new AtomicLong();

    private EgkController() {
    }

    /** 配置就绪/变更时重置内部退避器与计数。 */
    static void resetForConfig(EgkConfig cfg) {
        sMonitorBackoff = new EgkBackoff(
                cfg.getNotifyCheckIntervalMs(), cfg.getNotifyBackoffMaxMs());
        sDestroyRestartBackoff = new EgkBackoff(
                cfg.getDestroyRestartBaseDelayMs(), cfg.getDestroyRestartMaxDelayMs());
        sDestroyRestartAttempts = 0;
        sNotifyBlockedLogged = false;
        sAutoResolvedService = null;
        sStopping = false;
        sTimedOut = false;
        sOperationSeq.incrementAndGet();
        cancelDestroyRestart();
        if (sRequested) {
            MAIN.removeCallbacks(NOTIFY_MONITOR);
            sMonitorScheduled = false;
            scheduleMonitor();
        }
    }

    /** 由 Egk 在注册/注销屏幕广播接收器后同步，用于决定熄屏时是否保留低频兜底。 */
    static void setScreenReceiverRegistered(boolean registered) {
        sScreenReceiverRegistered = registered;
    }

    /**
     * 解析实际要接管的前台服务类名：显式配置直接返回；{@code autoServiceClass()} 时通过
     * PackageManager 从宿主 Manifest 自动挑选并缓存。
     */
    static String resolveServiceClassName(Context ctx, EgkConfig cfg) {
        if (cfg == null) return null;
        String configured = cfg.getServiceClassName();
        if (!cfg.isAutoService()) return configured;
        String cached = sAutoResolvedService;
        if (cached != null) return cached;
        if (ctx == null) return null;
        String picked = EgkServiceResolver.pickServiceClassName(ctx);
        if (picked != null) {
            sAutoResolvedService = picked;
            Egk.log("egk auto service resolved: " + picked);
        } else {
            Egk.log("egk auto service resolve failed: no service in host manifest");
        }
        return picked;
    }

    private static boolean isScreenInteractive(Context ctx) {
        if (ctx == null) return true;
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            return pm == null || pm.isInteractive();
        } catch (Throwable t) {
            return true;
        }
    }

    /** 屏幕亮起/熄灭时由 Egk 的屏幕广播接收器调用。 */
    static void onScreenStateChanged(final boolean screenOn) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                MAIN.removeCallbacks(NOTIFY_MONITOR);
                sMonitorScheduled = false;
                if (screenOn) {
                    if (!sRequested) return;
                    sMonitorBackoff.reset();
                    sMonitorScheduled = true;
                    MAIN.post(NOTIFY_MONITOR);
                    Egk.log("egk screen on: immediate notification check");
                } else {
                    Egk.log("egk screen off: notification monitor paused");
                }
            }
        });
    }

    private static final Runnable NOTIFY_MONITOR = new Runnable() {
        @Override
        public void run() {
            sMonitorScheduled = false;
            try {
                if (!sRequested) return;
                EgkConfig cfg = Egk.requireConfig();
                Context ctx = pickContext();
                Service svc = sServiceBacking();
                if (ctx == null) ctx = svc;
                if (ctx == null) return;
                if (!isScreenInteractive(ctx)) return;
                if (!areNotificationsEnabled(ctx, cfg)) {
                    if (!sNotifyBlockedLogged) {
                        Egk.log("egk notification disabled/restricted; backing off monitor");
                        sNotifyBlockedLogged = true;
                    }
                    sMonitorBackoff.nextDelayMs();
                    return;
                }
                sNotifyBlockedLogged = false;
                ensureChannel(ctx, cfg);
                if (!isNotificationAlive(ctx, cfg)) {
                    Egk.log("egk notification missing, re-posting");
                    boolean posted = false;
                    if (svc != null) {
                        try {
                            svc.startForeground(cfg.getNotificationId(), buildNotification(svc, cfg));
                            posted = true;
                            Egk.log("egk notification re-posted via startForeground");
                        } catch (Throwable t) {
                            Egk.log("egk re-startForeground failed", t);
                        }
                    }
                    if (!posted) {
                        try {
                            NotificationManager nm = (NotificationManager)
                                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                            if (nm != null) {
                                nm.notify(cfg.getNotificationId(), buildNotification(ctx, cfg));
                                posted = true;
                            }
                            Egk.log("egk notification re-posted via notify");
                        } catch (Throwable t) {
                            Egk.log("egk notify re-post failed", t);
                        }
                    }
                    if (posted) {
                        sMonitorBackoff.reset();
                    } else {
                        sMonitorBackoff.nextDelayMs();
                    }
                } else {
                    sMonitorBackoff.reset();
                }
            } catch (Throwable t) {
                Egk.log("egk notification monitor error", t);
            } finally {
                scheduleMonitor();
            }
        }
    };

    private static void scheduleMonitor() {
        if (!sRequested || sMonitorScheduled) return;
        Context ctx = pickContext();
        if (ctx != null && !isScreenInteractive(ctx)) {
            if (!sScreenReceiverRegistered) {
                sMonitorScheduled = true;
                MAIN.postDelayed(NOTIFY_MONITOR, SCREEN_OFF_FALLBACK_CHECK_MS);
            }
            return;
        }
        sMonitorScheduled = true;
        MAIN.postDelayed(NOTIFY_MONITOR, sMonitorBackoff.currentMs());
    }

    /** 通知总开关关闭或通道被设为「关闭」时视为不可用，避免每 2 秒无限重发。 */
    private static boolean areNotificationsEnabled(Context ctx, EgkConfig cfg) {
        if (ctx == null) return false;
        try {
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return false;
            if (!nm.areNotificationsEnabled()) return false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationChannel ch = nm.getNotificationChannel(cfg.getChannelId());
                if (ch != null && ch.getImportance() == NotificationManager.IMPORTANCE_NONE) {
                    return false;
                }
            }
            return true;
        } catch (Throwable t) {
            return true;
        }
    }

    static void refreshNotification() {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if (!sRequested) return;
                EgkConfig cfg = Egk.requireConfig();
                Context ctx = pickContext();
                Service svc = sServiceBacking();
                if (ctx == null) ctx = svc;
                if (ctx == null) return;
                if (!areNotificationsEnabled(ctx, cfg)) {
                    Egk.log("egk refreshNotification skipped: notifications disabled");
                    return;
                }
                ensureChannel(ctx, cfg);
                try {
                    if (svc != null) {
                        startForegroundCompat(svc, cfg.getNotificationId(),
                                buildNotification(svc, cfg), currentFgsType(svc, cfg));
                    } else {
                        NotificationManager nm = (NotificationManager)
                                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                        if (nm != null) {
                            nm.notify(cfg.getNotificationId(), buildNotification(ctx, cfg));
                        }
                    }
                    Egk.log("egk notification refreshed");
                } catch (Throwable t) {
                    Egk.log("egk refreshNotification failed", t);
                }
            }
        });
    }

    private static void stopMonitor() {
        MAIN.removeCallbacks(NOTIFY_MONITOR);
        sMonitorScheduled = false;
        sMonitorBackoff.reset();
        sNotifyBlockedLogged = false;
    }

    private static boolean isNotificationAlive(Context ctx, EgkConfig cfg) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        try {
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return true;
            StatusBarNotification[] list = nm.getActiveNotifications();
            if (list == null) return false;
            String pkg = ctx.getPackageName();
            int id = cfg.getNotificationId();
            for (StatusBarNotification sbn : list) {
                if (sbn == null) continue;
                if (sbn.getId() == id && pkg.equals(sbn.getPackageName())) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && sbn.getNotification() != null) {
                        String channelId = sbn.getNotification().getChannelId();
                        if (channelId != null && !cfg.getChannelId().equals(channelId)) continue;
                    }
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            return true;
        }
    }

    static boolean isRequested() {
        return sRequested;
    }

    static boolean isActive() {
        return sRequested;
    }

    static boolean isOurNotification() {
        return sOurNotification;
    }

    /** 按 Service 实例判断是否由我们接管，避免误伤宿主原生服务实例。 */
    static boolean isOurService(Service service) {
        if (service == null) return false;
        Service ours = sServiceBacking();
        return ours != null && ours == service;
    }

    static boolean isServiceBound() {
        return sServiceBacking() != null;
    }

    static boolean isScreenInteractiveNow() {
        return isScreenInteractive(pickContext());
    }

    static void noteActivityContext(Context ctx) {
        if (ctx != null) sLastContext = new WeakReference<Context>(ctx);
    }

    static boolean isOurAction(Intent intent) {
        if (intent == null) return false;
        EgkConfig cfg = Egk.config();
        if (cfg == null) return false;
        String a = intent.getAction();
        return cfg.getActionStart().equals(a) || cfg.getActionStop().equals(a)
                || Egk.ACTION_WATCHDOG.equals(a);
    }

    static void onForegroundActivity(Context ctx, boolean enabled) {
        if (ctx != null) sLastContext = new WeakReference<Context>(ctx);
        if (enabled) {
            start(ctx);
        } else {
            stop(ctx);
        }
    }

    private static boolean isMainThread() {
        return Looper.myLooper() == Looper.getMainLooper();
    }

    /** 所有状态变更都在主线程串行执行；后台线程投递的任务若已过期（序号变化）则直接丢弃。 */
    private static void runSerialized(final long seq, final Runnable action) {
        Runnable guarded = new Runnable() {
            @Override
            public void run() {
                if (seq != sOperationSeq.get()) return;
                action.run();
            }
        };
        if (isMainThread()) {
            guarded.run();
        } else {
            MAIN.post(guarded);
        }
    }

    static void onPrefsChanged(final boolean enabled) {
        // 统一在主线程执行启停，避免 JS Bridge / 广播线程更新通知或启动服务。
        final long seq = sOperationSeq.incrementAndGet();
        runSerialized(seq, new Runnable() {
            @Override
            public void run() {
                Context ctx = pickContext();
                if (ctx == null) {
                    if (!enabled) {
                        sRequested = false;
                        sStopping = true;
                        stopMonitor();
                        cancelDestroyRestart();
                    }
                    return;
                }
                if (enabled) {
                    startOnMain(ctx, false);
                } else {
                    stopOnMain(ctx);
                }
            }
        });
    }

    static void start(final Context ctx) {
        final long seq = sOperationSeq.incrementAndGet();
        runSerialized(seq, new Runnable() {
            @Override
            public void run() {
                startOnMain(ctx, false);
            }
        });
    }

    private static void startOnMain(Context ctx, boolean autoRestart) {
        if (ctx == null) return;
        EgkConfig cfg = Egk.requireConfig();
        sStopping = false;
        sTimedOut = false;
        if (!autoRestart) {
            sDestroyRestartAttempts = 0;
            sDestroyRestartBackoff.reset();
        }
        if (sRequested) {
            scheduleMonitor();
            return;
        }
        String serviceClass = resolveServiceClassName(ctx, cfg);
        if (serviceClass == null) {
            sRequested = false;
            Egk.log("egk start skipped: serviceClassName unresolved");
            return;
        }
        // 进程外看门狗：FGS 启动失败（如 Android 12+ 后台限制）时，由闹钟 / 持久任务稍后重试。
        if (cfg.isWatchdogEnabled()) EgkWatchdog.arm(ctx);
        try {
            Intent i = new Intent(cfg.getActionStart());
            i.setClassName(ctx.getPackageName(), serviceClass);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(i);
            } else {
                ctx.startService(i);
            }
            sRequested = true;
            scheduleMonitor();
            Egk.log(autoRestart
                    ? "egk auto-restart requested attempt=" + sDestroyRestartAttempts
                    : "egk startForegroundService requested");
        } catch (Throwable t) {
            sRequested = false;
            Egk.log("egk FGS start deferred to background restrictions/watchdog: ", t);
        }
    }

    static void stop(final Context ctx) {
        final long seq = sOperationSeq.incrementAndGet();
        runSerialized(seq, new Runnable() {
            @Override
            public void run() {
                stopOnMain(ctx);
            }
        });
    }

    private static void stopOnMain(Context ctx) {
        EgkConfig cfg = Egk.config();
        sStopping = true;
        sTimedOut = false;
        sRequested = false;
        sDestroyRestartAttempts = 0;
        sDestroyRestartBackoff.reset();
        cancelDestroyRestart();
        stopMonitor();
        sService = new WeakReference<Service>(null);
        sOurNotification = false;
        if (ctx == null) ctx = pickContext();
        if (ctx != null) EgkWatchdog.disarm(ctx);
        if (ctx == null || cfg == null) {
            Egk.notifyStateChanged();
            return;
        }
        String serviceClass = resolveServiceClassName(ctx, cfg);
        if (serviceClass != null) {
            try {
                Intent i = new Intent(cfg.getActionStop());
                i.setClassName(ctx.getPackageName(), serviceClass);
                ctx.stopService(i);
                Egk.log("egk stopService requested");
            } catch (Throwable t) {
                Egk.log("egk stop failed", t);
            }
        }
        cancelNotification(ctx, cfg);
        Egk.notifyStateChanged();
    }

    private static void cancelNotification(Context ctx, EgkConfig cfg) {
        if (ctx == null || cfg == null) return;
        try {
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(cfg.getNotificationId());
        } catch (Throwable t) {
            Egk.log("egk cancelNotification failed", t);
        }
    }

    /** 宿主在目标服务的 onStartCommand 中拦截到 SDK 的 action 时调用。 */
    static int onStartCommand(Service service, Intent intent) {
        EgkConfig cfg = Egk.config();
        String action = intent == null ? null : intent.getAction();
        if (cfg == null) {
            Egk.log("egk onStartCommand without config; stopSelf");
            sStopping = true;
            stopSelfQuietly(service);
            return Service.START_NOT_STICKY;
        }
        if (action == null && !Egk.isEnabled()) {
            Egk.log("egk null-intent restart ignored: disabled");
            sStopping = true;
            EgkWatchdog.disarm(service);
            stopSelfQuietly(service);
            return Service.START_NOT_STICKY;
        }
        if (Egk.ACTION_WATCHDOG.equals(action)) {
            if (!Egk.isEnabled()) {
                Egk.log("egk watchdog fire ignored: disabled");
                sStopping = true;
                EgkWatchdog.disarm(service);
                stopSelfQuietly(service);
                return Service.START_NOT_STICKY;
            }
            Egk.log("egk watchdog fire: restoring keepalive");
        }
        if (cfg.getActionStop().equals(action)) {
            Egk.log("egk ACTION_STOP received");
            sStopping = true;
            sTimedOut = false;
            sRequested = false;
            stopMonitor();
            cancelDestroyRestart();
            sDestroyRestartAttempts = 0;
            sDestroyRestartBackoff.reset();
            sService = new WeakReference<Service>(null);
            sOurNotification = false;
            cancelNotification(service, cfg);
            if (cfg.isWatchdogEnabled()) EgkWatchdog.disarm(service);
            stopSelfQuietly(service);
            Egk.notifyStateChanged();
            return Service.START_NOT_STICKY;
        }
        if (sStopping) {
            // stop()/shutdown() 与迟到的 startForegroundService/START_STICKY 竞争时，停止优先。
            Egk.log("egk start ignored: stop already requested");
            sRequested = false;
            sTimedOut = false;
            sOurNotification = false;
            sService = new WeakReference<Service>(null);
            sDestroyRestartAttempts = 0;
            sDestroyRestartBackoff.reset();
            cancelNotification(service, cfg);
            if (cfg.isWatchdogEnabled()) EgkWatchdog.disarm(service);
            stopSelfQuietly(service);
            Egk.notifyStateChanged();
            return Service.START_NOT_STICKY;
        }
        try {
            Context app = service.getApplicationContext();
            if (app != null) sLastContext = new WeakReference<Context>(app);
            sService = new WeakReference<Service>(service);
            sStopping = false;
            ensureChannel(service, cfg);
            Notification n = buildNotification(service, cfg);
            int fgsType = currentFgsType(service, cfg);
            startForegroundCompat(service, cfg.getNotificationId(), n, fgsType);
            sRequested = true;
            sOurNotification = true;
            sDestroyRestartAttempts = 0;
            sDestroyRestartBackoff.reset();
            if (cfg.isWatchdogEnabled()) EgkWatchdog.arm(service);
            scheduleMonitor();
            Egk.log("egk foreground service started fgsType=" + fgsType);
            Egk.notifyStateChanged();
            return Service.START_STICKY;
        } catch (Throwable t) {
            Egk.log("egk startForeground failed", t);
            sRequested = false;
            sOurNotification = false;
            sService = new WeakReference<Service>(null);
            sStopping = true;
            if (cfg.isWatchdogEnabled()) EgkWatchdog.arm(service);
            // 已经通过 startForegroundService 启动时，若 startForeground 被拒绝，
            // 必须主动 stopSelf，避免系统因“未调用 startForeground”再抛异常。
            stopSelfQuietly(service);
            Egk.notifyStateChanged();
            return Service.START_NOT_STICKY;
        }
    }

    /** Android 15+ 前台服务超时：记录并主动 stopSelf；销毁后跳过立即重启，交由看门狗/前台恢复。 */
    static void onTimeout(Service service, int startId, int fgsType) {
        Egk.log("keepalive onTimeout startId=" + startId + " fgsType=" + fgsType);
        sTimedOut = true;
        try {
            if (service != null) {
                service.stopForeground(true);
                service.stopSelf();
            }
        } catch (Throwable t) {
            Egk.log("keepalive onTimeout stopSelf failed", t);
        }
        Egk.notifyStateChanged();
    }

    static void onDestroyHook(final Service service) {
        EgkConfig cfg = Egk.config();
        cancelDestroyRestart();
        stopMonitor();
        sRequested = false;
        sOurNotification = false;
        sService = new WeakReference<Service>(null);
        final Context app = service == null ? null : service.getApplicationContext();
        Egk.notifyStateChanged();
        try {
            if (service != null) service.stopForeground(true);
        } catch (Throwable ignored) {
        }
        final boolean stopping = sStopping;
        sStopping = false;
        if (stopping || !Egk.isEnabled()) {
            sTimedOut = false;
            sDestroyRestartAttempts = 0;
            sDestroyRestartBackoff.reset();
            if (!Egk.isEnabled() && app != null) EgkWatchdog.disarm(app);
            Egk.notifyStateChanged();
            return;
        }
        if (cfg == null) {
            sTimedOut = false;
            return;
        }
        if (app != null) {
            sLastContext = new WeakReference<Context>(app);
            if (cfg.isWatchdogEnabled()) EgkWatchdog.arm(app);
        }
        if (app == null) {
            sTimedOut = false;
            return;
        }
        if (sTimedOut) {
            sTimedOut = false;
            sDestroyRestartAttempts = 0;
            sDestroyRestartBackoff.reset();
            Egk.log("egk onTimeout: skip immediate auto-restart; waiting for watchdog/foreground");
            Egk.notifyStateChanged();
            return;
        }
        if (sDestroyRestartAttempts >= cfg.getDestroyRestartMaxAttempts()) {
            Egk.log("egk auto-restart limit reached (" + sDestroyRestartAttempts
                    + "); waiting for watchdog/foreground");
            return;
        }
        final long delayMs = sDestroyRestartBackoff.currentMs();
        sDestroyRestartAttempts++;
        sDestroyRestartBackoff.nextDelayMs();
        cancelDestroyRestart();
        Runnable task = new Runnable() {
            @Override
            public void run() {
                if (sDestroyRestartTask == this) sDestroyRestartTask = null;
                if (!Egk.isEnabled()) return;
                if (!sRequested) {
                    Egk.log("egk service destroyed while enabled; restarting attempt="
                            + sDestroyRestartAttempts + " delay=" + delayMs);
                    startOnMain(app, true);
                }
            }
        };
        sDestroyRestartTask = task;
        MAIN.postDelayed(task, delayMs);
    }

    /** 取消尚未执行的销毁退避重启任务（stop / 重新配置 / 再次进入销毁流程时调用）。 */
    private static void cancelDestroyRestart() {
        Runnable task = sDestroyRestartTask;
        sDestroyRestartTask = null;
        if (task != null) MAIN.removeCallbacks(task);
    }

    /** 服务被移出最近任务（用户上划清理）时调用：保活仍开启则重布防看门狗。 */
    static void onTaskRemoved(Service service) {
        EgkConfig cfg = Egk.config();
        Egk.log("egk onTaskRemoved keepalive still enabled=" + Egk.isEnabled());
        if (service == null || cfg == null) return;
        if (Egk.isEnabled() && cfg.isWatchdogEnabled()) EgkWatchdog.arm(service);
    }

    private static void stopSelfQuietly(Service service) {
        try {
            service.stopForeground(true);
        } catch (Throwable ignored) {
        }
        try {
            service.stopSelf();
        } catch (Throwable ignored) {
        }
    }

    /**
     * Android 14+ 要求 startForeground 声明 FGS 类型；类型不被允许（缺权限 / Manifest
     * 未声明该类型）时回退到两参 startForeground（沿用 Manifest 声明）。
     */
    private static void startForegroundCompat(Service service, int id, Notification n, int fgsType) {
        if (Build.VERSION.SDK_INT >= 29 && fgsType != EgkConfig.FGS_TYPE_MANIFEST) {
            int effectiveType = fgsType;
            if (fgsType == EgkConfig.FGS_TYPE_SPECIAL_USE && Build.VERSION.SDK_INT < 34) {
                effectiveType = EgkConfig.FGS_TYPE_MANIFEST;
            }
            if (effectiveType != EgkConfig.FGS_TYPE_MANIFEST) {
                try {
                    service.startForeground(id, n, effectiveType);
                    return;
                } catch (Throwable t) {
                    Egk.log("egk startForeground(type=" + effectiveType
                            + ") rejected, fallback to manifest type", t);
                }
            }
        }
        service.startForeground(id, n);
    }

    private static int currentFgsType(Context ctx, EgkConfig cfg) {
        String svc = resolveServiceClassName(ctx, cfg);
        int type = cfg.effectiveFgsTypeFor(svc);
        if (type == EgkConfig.FGS_TYPE_SPECIAL_USE && Build.VERSION.SDK_INT < 34) {
            return EgkConfig.FGS_TYPE_MANIFEST;
        }
        return type;
    }

    private static void ensureChannel(Context ctx, EgkConfig cfg) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        try {
            NotificationChannel ch = new NotificationChannel(cfg.getChannelId(), cfg.getChannelName(),
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription(cfg.getChannelDescription());
            ch.setShowBadge(false);
            ch.enableVibration(false);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        } catch (Throwable ignored) {
        }
    }

    private static Notification buildNotification(Context ctx, EgkConfig cfg) {
        String summary = "";
        try {
            if (cfg.getContentProvider() != null) {
                String c = cfg.getContentProvider().content(ctx);
                if (c != null) summary = c;
            }
        } catch (Throwable t) {
            Egk.log("egk contentProvider failed", t);
        }

        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) piFlags |= PendingIntent.FLAG_IMMUTABLE;

        PendingIntent contentPi = null;
        try {
            Intent open = null;
            if (cfg.getContentIntentProvider() != null) {
                open = cfg.getContentIntentProvider().create(ctx);
            } else {
                try {
                    open = ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
                } catch (Throwable ignored) {
                }
            }
            if (open != null) {
                contentPi = PendingIntent.getActivity(ctx, cfg.getNotificationId(), open, piFlags);
            }
        } catch (Throwable t) {
            Egk.log("egk contentIntent failed", t);
        }

        // 「停止服务」按钮：发回宿主进程内动态注册的接收器，把开关关闭并持久化。
        PendingIntent stopPi = null;
        try {
            Intent stop = new Intent(Egk.stopBroadcastAction(ctx));
            stop.setPackage(ctx.getPackageName());
            stopPi = PendingIntent.getBroadcast(ctx, cfg.getNotificationId() + 1, stop, piFlags);
        } catch (Throwable t) {
            Egk.log("egk stop PendingIntent failed", t);
        }

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(ctx, cfg.getChannelId());
        } else {
            b = new Notification.Builder(ctx);
        }
        int icon = ctx.getApplicationInfo().icon;
        if (icon == 0) icon = android.R.drawable.ic_dialog_info;
        b.setSmallIcon(icon)
                .setContentTitle(cfg.getNotificationTitle())
                .setContentText(summary)
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC);
        if (contentPi != null) b.setContentIntent(contentPi);
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            b.setColor(cfg.getNotificationColor());
        }
        String label = cfg.getNotificationActionLabel();
        if (stopPi != null && label != null && !label.isEmpty()) {
            b.addAction(new Notification.Action.Builder(0, label, stopPi).build());
        }
        return b.build();
    }

    static Context currentContext() {
        return pickContext();
    }

    private static Context pickContext() {
        Context ctx = sLastContext == null ? null : sLastContext.get();
        if (ctx != null) return ctx;
        return Egk.getHostContext();
    }

    private static Service sServiceBacking() {
        WeakReference<Service> ref = sService;
        return ref == null ? null : ref.get();
    }
}