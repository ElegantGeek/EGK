package io.github.elegantgeek.egk.sample;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import io.github.elegantgeek.egk.EgkConfig;
import io.github.elegantgeek.egk.Egk;
import io.github.elegantgeek.egk.EgkLanAddress;
import io.github.elegantgeek.egk.xposed.EgkXposed;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * 示例：把 WPSNoteMcp 原来的保活接回方式 1:1 用 EGK 重写（仅示意，不参与 SDK 打包）。
 */
public final class WpsNoteEgkSample extends XposedModule {
    private static final String TARGET_PKG = "cn.wps.ainote";
    private static final String PREFS = "wpsnote_mcp_settings";
    private static final String KEY_ENABLED = "keepalive_enabled";
    private static final String OPEN_AI_SETTINGS =
            "io.github.elegantgeek.wpsnotemcp.OPEN_AI_SETTINGS";
    private static final int PREFERRED_PORT = 8766;

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        if (!TARGET_PKG.equals(param.getPackageName())) return;
        ClassLoader cl = param.getClassLoader();

        EgkConfig config = new EgkConfig.Builder()
                // 复用 WPS 已声明的前台服务组件，只接管 SDK 自己的 action
                .serviceClassName("cn.wps.ainote.feature.shareimport.ShareImportForegroundService")
                .actionStart("io.github.elegantgeek.wpsnotemcp.action.KEEPALIVE_START")
                .actionStop("io.github.elegantgeek.wpsnotemcp.action.KEEPALIVE_STOP")
                .stopBroadcastAction("io.github.elegantgeek.wpsnotemcp.action.STOP_FROM_NOTIFICATION")
                .channelId("wpsnote_mcp_keepalive")
                .channelName("MCP 服务")
                .channelDescription("WPS 笔记 MCP 服务保活通知")
                .notificationId(0x5750)
                .notificationTitle("MCP 服务")
                .notificationActionLabel("停止服务")
                // 通知正文：优先局域网地址，没有则回落 127.0.0.1（实际使用宿主当前 boundPort）
                .contentProvider(ctx -> EgkLanAddress.endpointOrDefault(boundPort(), "/mcp"))
                // 点击通知正文：打开 WPS「设置 → AI 设置」
                .contentIntent(ctx -> {
                    Intent open = new Intent();
                    open.setClassName(ctx.getPackageName(), "cn.wps.ainote.ui.AppActivity");
                    open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    open.putExtra(OPEN_AI_SETTINGS, true);
                    return open;
                })
                .enabledController(new PrefsEnabledController())
                // 通知栏「停止服务」被点击：宿主同步关闭自己的服务（如 MCP）
                .enabledCallback(enabled -> applyHostRuntime(enabled))
                .build();

        Egk.init(config);
        EgkXposed.InstallResult r = EgkXposed.install(
                this, cl,
                "cn.wps.ainote.AINoteApplication",
                "cn.wps.ainote.ui.AppActivity",
                "cn.wps.ainote.feature.shareimport.ShareImportForegroundService");
        if (r.count() == 0) {
            // 记录失败原因，不要影响宿主启动
        }
    }

    /** 宿主的真实端口：这里用常量示意，实际应返回 McpServer.getBoundPort()。 */
    private static int boundPort() {
        return PREFERRED_PORT;
    }

    /** 宿主持久化开关后，同步自己的运行状态（原 applyConfig(true) 的非保活部分）。 */
    private static void applyHostRuntime(boolean enabled) {
        // 例如：McpServer.applyConfig(enabled, port);
    }

    /** 开关持久化在宿主私有偏好里（与 WPSNoteMcp 原实现相同）。 */
    private static final class PrefsEnabledController implements EgkConfig.EnabledController {
        @Override
        public boolean isEnabled() {
            Context ctx = Egk.getHostContext();
            if (ctx == null) return true;
            return prefs(ctx).getBoolean(KEY_ENABLED, true);
        }

        @Override
        public void setEnabled(boolean enabled) {
            Context ctx = Egk.getHostContext();
            if (ctx == null) return;
            prefs(ctx).edit().putBoolean(KEY_ENABLED, enabled).commit();
        }

        private static SharedPreferences prefs(Context ctx) {
            return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        }
    }
}