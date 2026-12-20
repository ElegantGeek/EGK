package io.github.elegantgeek.egk;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 开机 / 应用更新后恢复保活（仅 SDK / AAR 模式使用，Manifest 由 EGK AAR 自动合并）。
 *
 * 前提：宿主在 {@code Application.onCreate()} 中调用 {@link Egk#init(Context, EgkConfig)}，
 * 这样系统因 BOOT_COMPLETED 拉起进程时会先完成配置初始化，接收器随后才能按开关状态恢复保活。
 * Android 15+ 限制从 BOOT_COMPLETED 直接启动 dataSync 类 FGS 时会失败，此时由看门狗
 * （闹钟 / JobScheduler）在稍后重试，无需额外处理。
 */
public final class EgkBootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            String action = intent == null ? null : intent.getAction();
            Egk.log("EgkBootReceiver action=" + action);
            if (context == null) return;
            // 只响应受保护的系统广播（普通 App 无法伪造 BOOT_COMPLETED / MY_PACKAGE_REPLACED）。
            if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                    && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
                return;
            }
            EgkConfig cfg = Egk.config();
            if (cfg == null) {
                Egk.log("EgkBootReceiver skipped: Egk.init(Context, config) not called in Application.onCreate");
                return;
            }
            if (Egk.isEnabled()) {
                Egk.start(context);
                EgkWatchdog.arm(context);
            } else {
                EgkWatchdog.disarm(context);
            }
        } catch (Throwable t) {
            Egk.log("EgkBootReceiver error", t);
        }
    }
}