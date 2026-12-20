package io.github.elegantgeek.egk.sample;

import android.content.Context;

import io.github.elegantgeek.egk.Egk;
import io.github.elegantgeek.egk.EgkConfig;
import io.github.elegantgeek.egk.xposed.EgkXposed;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * LSPosed「零配置」通用保活示例：不写任何宿主类名。
 *
 * - EgkConfig.Builder#autoServiceClass()：运行时从目标 App Manifest 自动挑 FGS 组件
 *   （内置服务 > specialUse > dataSync > 其他 FGS > 普通 Service）；
 * - EgkXposed.installUniversal(...)：Hook Application.attachBaseContext / Instrumentation.callActivityOnResume /
 *   WebView.onPause + pauseTimers，并在拿到 Context 后自动 Hook 选中的服务。
 *
 * 只需把 TARGET_PKG 换成任意想保活的目标应用包名，并在模块 scope 里包含它。
 */
public final class UniversalEgkSample extends XposedModule {
    private static final String TARGET_PKG = "com.example.target";
    private String mProcessName;

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        mProcessName = param.getProcessName();
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        if (!TARGET_PKG.equals(param.getPackageName())) return;
        // 多进程宿主只在主进程安装
        if (mProcessName != null && !TARGET_PKG.equals(mProcessName)) return;

        EgkConfig config = new EgkConfig.Builder()
                .autoServiceClass()                  // 关键：自动解析宿主 FGS，通用任意 App
                .notificationTitle("后台保活")
                .notificationActionLabel("停止服务")
                .contentProvider(ctx -> "保活运行中")
                .enabledController(new PrefsEnabledController())
                .build();

        Egk.init(config);

        EgkXposed.InstallResult r = EgkXposed.installUniversal(this, param.getClassLoader());
        // 自检：r.count() >= 4（Application / Instrumentation / WebView.onPause / WebView.pauseTimers）
        // 服务 Hook 在 Application.attachBaseContext 拿到 Context 后自动补装，结果见 r.resolvedServiceClass。
    }

    /** 开关持久化在目标 App 私有偏好里（需在目标进程内读写）。 */
    private static final class PrefsEnabledController implements EgkConfig.EnabledController {
        private static final String PREFS = "egk_settings";
        private static final String KEY = "keepalive_enabled";

        @Override
        public boolean isEnabled() {
            Context ctx = Egk.getHostContext();
            if (ctx == null) return true;
            return prefs(ctx).getBoolean(KEY, true);
        }

        @Override
        public void setEnabled(boolean enabled) {
            Context ctx = Egk.getHostContext();
            if (ctx == null) return;
            prefs(ctx).edit().putBoolean(KEY, enabled).commit();
        }

        private static android.content.SharedPreferences prefs(Context ctx) {
            return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        }
    }
}