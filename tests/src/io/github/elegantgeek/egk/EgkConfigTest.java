package io.github.elegantgeek.egk;

/** EgkConfig 构建与默认值测试（只做内存对象操作，不调用 Android API）。 */
public class EgkConfigTest {
    private static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        boolean threw = false;
        try {
            new EgkConfig.Builder().build();
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw, "serviceClassName required");

        EgkConfig cfg = new EgkConfig.Builder()
                .serviceClassName("com.example.HostService")
                .projectName("TargetApp")
                .notificationTitle("旧标题（应忽略）")
                .notificationActionLabel("停止服务")
                .contentProvider(ctx -> "动态正文（应忽略）")
                .channelName("旧通道（应忽略）")
                .channelDescription("旧描述（应忽略）")
                .build();
        check("com.example.HostService".equals(cfg.getServiceClassName()), "service class");
        check("TargetApp".equals(cfg.getProjectName()), "project name");
        check("TargetApp 服务".equals(cfg.getNotificationTitle()), "fixed title");
        check("后台保活运行中".equals(cfg.getChannelDescription()), "fixed text");
        check("停止保活".equals(cfg.getNotificationActionLabel()), "fixed action label");
        check("TargetApp 服务".equals(cfg.getChannelName()), "channel title matches fixed title");
        check(cfg.getContentProvider() == null, "dynamic content provider ignored");
        check("EGK 服务".equals(new EgkConfig.Builder().serviceClassName("x").build()
                .getNotificationTitle()), "default project name");
        check(cfg.isWatchdogEnabled(), "watchdog default true");
        check(cfg.isJobWatchdogEnabled(), "jobWatchdog default true");
        check(cfg.getWatchdogIntervalMs() == 15L * 60L * 1000L, "watchdog interval 15m");
        check(cfg.getNotifyCheckIntervalMs() == 2000L, "monitor 2s");
        check(cfg.getNotifyBackoffMaxMs() == 60000L, "monitor max 60s");
        check(cfg.getDestroyRestartMaxAttempts() == 5, "restart max 5");
        check(cfg.getDestroyRestartBaseDelayMs() == 800L, "restart base 800ms");
        check(cfg.getDestroyRestartMaxDelayMs() == 60000L, "restart max 60s");
        check(cfg.getEnabledController().isEnabled(), "enabled by default");
        check(!cfg.isAutoService(), "explicit service is not auto");
        check(!cfg.isUsingBuiltInService(), "host service is not built-in");
        check(cfg.getEffectiveFgsType() == EgkConfig.FGS_TYPE_MANIFEST,
                "host service AUTO fgs type falls back to manifest");

        cfg.getEnabledController().setEnabled(false);
        check(!cfg.getEnabledController().isEnabled(), "enabled controller mutable");

        EgkConfig clamped = new EgkConfig.Builder()
                .serviceClassName("x")
                .notifyCheckIntervalMs(5000L)
                .notifyBackoffMaxMs(1000L)
                .destroyRestartBaseDelayMs(2000L)
                .destroyRestartMaxDelayMs(1000L)
                .watchdogIntervalMs(10L)
                .build();
        check(clamped.getNotifyBackoffMaxMs() == 5000L, "notify max clamped to interval");
        check(clamped.getDestroyRestartMaxDelayMs() == 2000L, "restart max clamped to base");
        check(clamped.getWatchdogIntervalMs() == 15L * 60L * 1000L,
                "watchdog interval below 60s ignored");

        EgkConfig builtIn = new EgkConfig.Builder().useBuiltInService().build();
        check(EgkKeepAliveService.class.getName().equals(builtIn.getServiceClassName()),
                "useBuiltInService selects EgkKeepAliveService");
        check(builtIn.isUsingBuiltInService(), "built-in flag");
        check(builtIn.getEffectiveFgsType() == EgkConfig.FGS_TYPE_SPECIAL_USE,
                "built-in -> specialUse (no dataSync 6h timeout)");
        check(builtIn.effectiveFgsTypeFor(EgkKeepAliveService.class.getName())
                == EgkConfig.FGS_TYPE_SPECIAL_USE, "effective type by resolved class");

        EgkConfig explicitType = new EgkConfig.Builder()
                .useBuiltInService()
                .foregroundServiceType(EgkConfig.FGS_TYPE_DATA_SYNC)
                .build();
        check(explicitType.getEffectiveFgsType() == EgkConfig.FGS_TYPE_DATA_SYNC,
                "explicit fgs type wins");

        EgkConfig auto = new EgkConfig.Builder().autoServiceClass().build();
        check(auto.isAutoService(), "autoServiceClass flag");
        check(EgkConfig.AUTO_SERVICE_CLASS.equals(auto.getServiceClassName()), "auto sentinel");
        check(auto.getEffectiveFgsType() == EgkConfig.FGS_TYPE_MANIFEST,
                "auto unresolved -> manifest type");
        check(auto.effectiveFgsTypeFor(EgkKeepAliveService.class.getName())
                == EgkConfig.FGS_TYPE_SPECIAL_USE, "auto resolved to built-in -> specialUse");

        EgkConfig disabled = new EgkConfig.Builder()
                .serviceClassName("x")
                .watchdogEnabled(false)
                .jobWatchdogEnabled(false)
                .build();
        check(!disabled.isWatchdogEnabled(), "watchdog off");
        check(!disabled.isJobWatchdogEnabled(), "jobWatchdog off");

        System.out.println("EgkConfigTest OK");
    }
}