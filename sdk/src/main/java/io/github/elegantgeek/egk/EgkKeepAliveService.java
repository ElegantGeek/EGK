package io.github.elegantgeek.egk;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/**
 * EGK 内置前台服务（零 Hook / 纯 SDK 模式使用）。
 *
 * 宿主集成 AAR/jar 后无需自己写 Service：
 * <pre>
 * new EgkConfig.Builder().useBuiltInService()...
 * </pre>
 * 并在宿主 AndroidManifest.xml 申请（AAR 已自动合并权限声明，仅用 jar 时需自行声明）：
 * <pre>
 * &lt;uses-permission android:name="android.permission.FOREGROUND_SERVICE" /&gt;
 * &lt;uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" /&gt;
 * &lt;uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" /&gt;
 * &lt;uses-permission android:name="android.permission.POST_NOTIFICATIONS" /&gt;   // Android 13+
 * &lt;uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" /&gt;
 * </pre>
 * 本类由 SDK 的 AAR Manifest 自动注册（exported=false, foregroundServiceType=specialUse|dataSync）。
 *
 * 说明：LSPosed 模块模式下目标 App 的 Manifest 不会合并模块的 Service，仍需复用目标
 * 已声明的 FGS 组件（serviceClassName(...) + EgkXposed）。
 */
public final class EgkKeepAliveService extends Service {

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return EgkController.onStartCommand(this, intent);
    }

    @Override
    public void onDestroy() {
        try {
            EgkController.onDestroyHook(this);
        } catch (Throwable t) {
            Egk.log("EgkKeepAliveService onDestroy error", t);
        }
        super.onDestroy();
    }

    /** 用户从最近任务划掉宿主时：SDK 侧重新布防看门狗。 */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        try {
            EgkController.onTaskRemoved(this);
        } catch (Throwable t) {
            Egk.log("EgkKeepAliveService onTaskRemoved error", t);
        }
        super.onTaskRemoved(rootIntent);
    }

    /**
     * Android 15+ (API 35) 前台服务超时回调。此处仅记录，交由 SDK 退避/重启逻辑处理。
     * 编译目标为 android-33，故不加 @Override（高版本系统会按签名虚分派到本方法）。
     */
    public void onTimeout(int startId, int fgsType) {
        EgkController.onTimeout(this, startId, fgsType);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}