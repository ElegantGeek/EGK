package io.github.elegantgeek.egk.sample;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import io.github.elegantgeek.egk.EgkConfig;
import io.github.elegantgeek.egk.Egk;
import io.github.elegantgeek.egk.xposed.EgkXposed;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * 示例：把 WPSNoteMcp 原来的保活接回方式 1:1 用 EGK 重写（仅示意，不参与 SDK 打包）。
 *
 * 运行位置：本模块 APK 只负责注入 Hook；保活逻辑在 WPS 主进程内运行，复用 WPS 已有的
 * ShareImportForegroundService 和通知，不是模块 APK 自己启动服务或保活。
 */
public final class WpsNoteEgkSample extends XposedModule {
    private static final String TARGET_PKG = "cn.wps.ainote";
    private static final String PREFS = "wpsnote_mcp_settings";
    private static final String KEY_ENABLED = "keepalive_enabled";
    private static final String OPEN_AI_SETTINGS =
            "io.github.elegantgeek.wpsnotemcp.OPEN_AI_SETTINGS";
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
                .notificationId(0x5750)
                .projectName("WPS笔记")              // 目标 App 项目名（不是模块名）：WPS笔记 服务 / 后台保活运行中 / 停止保活
                // 点击通知正文：打开 WPS「设置 → AI 设置」
                .contentIntent(ctx -> {
                    Intent open = new Intent();
                    open.setClassName(ctx.getPackageName(), "cn.wps.ainote.ui.AppActivity");
                    open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    open.putExtra(OPEN_AI_SETTINGS, true);
                    return open;
                })
                .enabledController(new PrefsEnabledController())
                // 通知栏「停止保活」被点击：宿主同步关闭自己的服务（如 MCP）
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