package io.github.elegantgeek.egk;

import android.content.Context;
import android.content.Intent;

/**
 * EGK 配置。通过 {@link Builder} 构造，必填项只有 {@link #getServiceClassName()}。
 *
 * EGK 3.x 采用纯通知驱动保活：不使用音频、WakeLock、WifiLock，避免额外耗电。
 *
 * 保活通知使用固定模板，接入方只能设置 {@code projectName}：
 * 标题 {@code <项目名> 服务}、正文 {@code 后台保活运行中}、唯一操作 {@code 停止保活}。
 */
public final class EgkConfig {

    /** {@link Builder#autoServiceClass()} 使用的懒解析哨兵值（运行时由 {@link EgkServiceResolver} 从宿主 Manifest 挑选）。 */
    public static final String AUTO_SERVICE_CLASS = "@auto";

    /** 未显式指定项目名时的默认前缀。 */
    public static final String DEFAULT_PROJECT_NAME = "EGK";
    /** 固定通知标题后缀：{@code <项目名> 服务}。 */
    public static final String NOTIFICATION_TITLE_SUFFIX = " 服务";
    /** 固定通知正文。 */
    public static final String NOTIFICATION_TEXT = "后台保活运行中";
    /** 固定通知唯一操作按钮。 */
    public static final String NOTIFICATION_ACTION_LABEL = "停止保活";

    /** 不显式传 FGS 类型，直接调用两参 startForeground（由宿主 Manifest 声明的类型决定）。 */
    public static final int FGS_TYPE_MANIFEST = 0;
    /** {@code ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC}，需 FOREGROUND_SERVICE_DATA_SYNC 权限。 */
    public static final int FGS_TYPE_DATA_SYNC = 1;
    /** Android 14+ 的 {@code specialUse} 类型（本地常驻服务，无 dataSync 的 6 小时超时限制）。 */
    public static final int FGS_TYPE_SPECIAL_USE = 0x40000000;
    /** 自动：内置服务使用 specialUse（旧系统退回 Manifest 声明）；宿主已有服务沿用 Manifest 声明。 */
    public static final int FGS_TYPE_AUTO = -1;

    /**
     * 旧版通知正文提供者。
     *
     * @deprecated 保活通知正文已固定为 {@link #NOTIFICATION_TEXT}，该接口仅为兼容保留，不再被调用。
     */
    @Deprecated
    public interface ContentProvider {
        String content(Context context);
    }

    /** 点击通知正文时打开的 Intent 提供者（可返回 null 表示不响应点击）。 */
    public interface IntentProvider {
        Intent create(Context context);
    }

    /** 宿主开关状态读写接口：通常是宿主自己的 SharedPreferences。 */
    public interface EnabledController {
        boolean isEnabled();

        void setEnabled(boolean enabled);
    }

    /** 宿主开关状态变化回调（通知栏「停止保活」被点击时会收到 false）。 */
    public interface EnabledCallback {
        void onChanged(boolean enabled);
    }

    private final String serviceClassName;
    private final String actionStart;
    private final String actionStop;
    private final String stopBroadcastAction;
    private final String channelId;
    private final String projectName;
    private final int notificationId;
    private final int notificationColor;
    private final IntentProvider contentIntentProvider;
    private final EnabledController enabledController;
    private final EnabledCallback enabledCallback;
    private final EgkLog log;
    private final long notifyCheckIntervalMs;
    private final long notifyBackoffMaxMs;
    private final int destroyRestartMaxAttempts;
    private final long destroyRestartBaseDelayMs;
    private final long destroyRestartMaxDelayMs;
    private final boolean watchdogEnabled;
    private final boolean jobWatchdogEnabled;
    private final long watchdogIntervalMs;
    private final int fgsType;

    private EgkConfig(Builder b) {
        this.serviceClassName = b.serviceClassName;
        this.actionStart = b.actionStart;
        this.actionStop = b.actionStop;
        this.stopBroadcastAction = b.stopBroadcastAction;
        this.channelId = b.channelId;
        this.projectName = b.projectName;
        this.notificationId = b.notificationId;
        this.notificationColor = b.notificationColor;
        this.contentIntentProvider = b.contentIntentProvider;
        this.enabledController = b.enabledController != null
                ? b.enabledController : new InMemoryEnabledController(true);
        this.enabledCallback = b.enabledCallback;
        this.log = b.log != null ? b.log : EgkLog.DEFAULT;
        this.notifyCheckIntervalMs = b.notifyCheckIntervalMs;
        this.notifyBackoffMaxMs = b.notifyBackoffMaxMs;
        this.destroyRestartMaxAttempts = b.destroyRestartMaxAttempts;
        this.destroyRestartBaseDelayMs = b.destroyRestartBaseDelayMs;
        this.destroyRestartMaxDelayMs = b.destroyRestartMaxDelayMs;
        this.watchdogEnabled = b.watchdogEnabled;
        this.jobWatchdogEnabled = b.jobWatchdogEnabled;
        this.watchdogIntervalMs = b.watchdogIntervalMs;
        this.fgsType = b.fgsType;
    }

    public String getServiceClassName() {
        return serviceClassName;
    }

    public String getActionStart() {
        return actionStart;
    }

    public String getActionStop() {
        return actionStop;
    }

    public String getStopBroadcastAction() {
        return stopBroadcastAction;
    }

    public String getChannelId() {
        return channelId;
    }

    public String getChannelName() {
        return getNotificationTitle();
    }

    public String getChannelDescription() {
        return NOTIFICATION_TEXT;
    }

    /** 项目名（通知标题前缀）：普通 App 为自己的项目名；LSPosed 模式为目标 App 的项目名/显示名。 */
    public String getProjectName() {
        return projectName;
    }

    public int getNotificationId() {
        return notificationId;
    }

    /** 固定通知标题：{@code <项目名> 服务}。 */
    public String getNotificationTitle() {
        return projectName + NOTIFICATION_TITLE_SUFFIX;
    }

    public int getNotificationColor() {
        return notificationColor;
    }

    /** 固定通知唯一操作：{@link #NOTIFICATION_ACTION_LABEL}。 */
    public String getNotificationActionLabel() {
        return NOTIFICATION_ACTION_LABEL;
    }

    /** @deprecated 固定模板不再使用动态正文，始终返回 {@code null}。 */
    @Deprecated
    public ContentProvider getContentProvider() {
        return null;
    }

    public IntentProvider getContentIntentProvider() {
        return contentIntentProvider;
    }

    public EnabledController getEnabledController() {
        return enabledController;
    }

    public EnabledCallback getEnabledCallback() {
        return enabledCallback;
    }

    public EgkLog getLog() {
        return log;
    }

    public long getNotifyCheckIntervalMs() {
        return notifyCheckIntervalMs;
    }

    public long getNotifyBackoffMaxMs() {
        return notifyBackoffMaxMs;
    }

    public int getDestroyRestartMaxAttempts() {
        return destroyRestartMaxAttempts;
    }

    public long getDestroyRestartBaseDelayMs() {
        return destroyRestartBaseDelayMs;
    }

    public long getDestroyRestartMaxDelayMs() {
        return destroyRestartMaxDelayMs;
    }

    public boolean isWatchdogEnabled() {
        return watchdogEnabled;
    }

    public boolean isJobWatchdogEnabled() {
        return jobWatchdogEnabled;
    }

    public long getWatchdogIntervalMs() {
        return watchdogIntervalMs;
    }

    public int getFgsType() {
        return fgsType;
    }

    /** 是否配置为自动挑选宿主服务（LSPosed 通用模式）。 */
    public boolean isAutoService() {
        return AUTO_SERVICE_CLASS.equals(serviceClassName);
    }

    /** 是否使用 EGK 内置前台服务（SDK / AAR 模式）。 */
    public boolean isUsingBuiltInService() {
        return EgkKeepAliveService.class.getName().equals(serviceClassName);
    }

    /** 生效的 FGS 类型：{@link #FGS_TYPE_AUTO} 在这里解析成具体值。 */
    public int getEffectiveFgsType() {
        return effectiveFgsTypeFor(serviceClassName);
    }

    int effectiveFgsTypeFor(String resolvedServiceClass) {
        if (fgsType != FGS_TYPE_AUTO) return fgsType;
        boolean builtIn = EgkKeepAliveService.class.getName().equals(resolvedServiceClass);
        if (!builtIn) return FGS_TYPE_MANIFEST;
        return FGS_TYPE_SPECIAL_USE;
    }

    /** 默认内存开关（初值 true）。 */
    public static final class InMemoryEnabledController implements EnabledController {
        private volatile boolean enabled;

        public InMemoryEnabledController(boolean initial) {
            this.enabled = initial;
        }

        @Override
        public boolean isEnabled() {
            return enabled;
        }

        @Override
        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }

    public static final class Builder {
        private String serviceClassName;
        private String actionStart = "io.github.elegantgeek.egk.action.START";
        private String actionStop = "io.github.elegantgeek.egk.action.STOP";
        private String stopBroadcastAction;
        private String channelId = "egk_service";
        private String projectName = DEFAULT_PROJECT_NAME;
        private int notificationId = 0x5750;
        private int notificationColor = 0xFF313333;
        private IntentProvider contentIntentProvider;
        private EnabledController enabledController;
        private EnabledCallback enabledCallback;
        private EgkLog log = EgkLog.DEFAULT;
        private long notifyCheckIntervalMs = 2000L;
        private long notifyBackoffMaxMs = 60000L;
        private int destroyRestartMaxAttempts = 5;
        private long destroyRestartBaseDelayMs = 800L;
        private long destroyRestartMaxDelayMs = 60000L;
        private boolean watchdogEnabled = true;
        private boolean jobWatchdogEnabled = true;
        private long watchdogIntervalMs = 15L * 60L * 1000L;
        private int fgsType = FGS_TYPE_AUTO;

        /** 必填：宿主要接管的前台服务类名（该服务会被 Hook onStartCommand/onDestroy/onTimeout）。 */
        public Builder serviceClassName(String value) {
            this.serviceClassName = value;
            return this;
        }

        /**
         * LSPosed「零配置」通用模式：不指定宿主服务类名，运行时由 {@link EgkServiceResolver}
         * 通过 PackageManager 从目标 App Manifest 自动挑选最合适的 FGS 组件
         * （内置服务 &gt; specialUse &gt; dataSync &gt; 其他 FGS &gt; 普通 Service）。
         */
        public Builder autoServiceClass() {
            this.serviceClassName = AUTO_SERVICE_CLASS;
            return this;
        }

        /**
         * 纯 SDK（零 Hook）模式：使用 EGK 内置的 {@link EgkKeepAliveService} 作为前台服务。
         * 宿主通过 AAR/jar 集成即可，无需自己声明或 Hook 任何 Service。
         */
        public Builder useBuiltInService() {
            this.serviceClassName = EgkKeepAliveService.class.getName();
            return this;
        }

        public Builder actionStart(String value) {
            this.actionStart = value;
            return this;
        }

        public Builder actionStop(String value) {
            this.actionStop = value;
            return this;
        }

        /**
         * 通知「停止保活」按钮广播的 action。默认按宿主包名生成：
         * {@code <packageName>.action.EGK_STOP_FROM_NOTIFICATION}（在 init(Context) 时确定）。
         */
        public Builder stopBroadcastAction(String value) {
            this.stopBroadcastAction = value;
            return this;
        }

        public Builder channelId(String value) {
            this.channelId = value;
            return this;
        }

        /**
         * 设置项目名，用于生成固定标题 {@code <项目名> 服务}；空白值忽略。
         * 普通 App 填自己的项目名；LSPosed 模块填目标 App 的项目名/显示名（不是模块自身名）。
         */
        public Builder projectName(String value) {
            if (value != null && !value.trim().isEmpty()) {
                this.projectName = value.trim();
            }
            return this;
        }

        /** @deprecated 通知通道名固定为 {@code <项目名> 服务}，此方法仅为兼容保留。 */
        @Deprecated
        public Builder channelName(String value) {
            return this;
        }

        /** @deprecated 通知通道描述固定为 {@link #NOTIFICATION_TEXT}，此方法仅为兼容保留。 */
        @Deprecated
        public Builder channelDescription(String value) {
            return this;
        }

        public Builder notificationId(int value) {
            this.notificationId = value;
            return this;
        }

        /** @deprecated 通知标题固定为 {@code <项目名> 服务}，此方法仅为兼容保留。 */
        @Deprecated
        public Builder notificationTitle(String value) {
            return this;
        }

        public Builder notificationColor(int value) {
            this.notificationColor = value;
            return this;
        }

        /** @deprecated 通知操作固定为 {@link #NOTIFICATION_ACTION_LABEL}，此方法仅为兼容保留。 */
        @Deprecated
        public Builder notificationActionLabel(String value) {
            return this;
        }

        /** @deprecated 通知正文固定为 {@link #NOTIFICATION_TEXT}，此方法仅为兼容保留。 */
        @Deprecated
        public Builder contentProvider(ContentProvider value) {
            return this;
        }

        public Builder contentIntent(IntentProvider value) {
            this.contentIntentProvider = value;
            return this;
        }

        public Builder enabledController(EnabledController value) {
            this.enabledController = value;
            return this;
        }

        public Builder enabledCallback(EnabledCallback value) {
            this.enabledCallback = value;
            return this;
        }

        public Builder log(EgkLog value) {
            this.log = value;
            return this;
        }

        public Builder notifyCheckIntervalMs(long value) {
            if (value > 0L) this.notifyCheckIntervalMs = value;
            return this;
        }

        public Builder notifyBackoffMaxMs(long value) {
            if (value > 0L) this.notifyBackoffMaxMs = value;
            return this;
        }

        public Builder destroyRestartMaxAttempts(int value) {
            if (value >= 0) this.destroyRestartMaxAttempts = value;
            return this;
        }

        public Builder destroyRestartBaseDelayMs(long value) {
            if (value > 0L) this.destroyRestartBaseDelayMs = value;
            return this;
        }

        public Builder destroyRestartMaxDelayMs(long value) {
            if (value > 0L) this.destroyRestartMaxDelayMs = value;
            return this;
        }

        /** 进程外看门狗总开关（AlarmManager 心跳 + 内置服务的 JobScheduler 持久任务），默认开。 */
        public Builder watchdogEnabled(boolean value) {
            this.watchdogEnabled = value;
            return this;
        }

        /** 是否额外使用 JobScheduler 持久任务看门狗（仅内置服务模式生效），默认开。 */
        public Builder jobWatchdogEnabled(boolean value) {
            this.jobWatchdogEnabled = value;
            return this;
        }

        /** 看门狗心跳间隔（毫秒），默认 15 分钟；JobScheduler 周期下限按系统 15 分钟处理。 */
        public Builder watchdogIntervalMs(long value) {
            if (value >= 60000L) this.watchdogIntervalMs = value;
            return this;
        }

        /** 显式指定 startForeground 的 FGS 类型（{@link #FGS_TYPE_DATA_SYNC} / {@link #FGS_TYPE_SPECIAL_USE} / {@link #FGS_TYPE_MANIFEST} / {@link #FGS_TYPE_AUTO}）。 */
        public Builder foregroundServiceType(int value) {
            this.fgsType = value;
            return this;
        }

        public EgkConfig build() {
            if (serviceClassName == null || serviceClassName.trim().isEmpty()) {
                throw new IllegalArgumentException("serviceClassName is required");
            }
            if (notifyBackoffMaxMs < notifyCheckIntervalMs) {
                notifyBackoffMaxMs = notifyCheckIntervalMs;
            }
            if (destroyRestartMaxDelayMs < destroyRestartBaseDelayMs) {
                destroyRestartMaxDelayMs = destroyRestartBaseDelayMs;
            }
            return new EgkConfig(this);
        }
    }
}