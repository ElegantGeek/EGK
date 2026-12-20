package io.github.elegantgeek.egk;

import android.app.job.JobParameters;
import android.app.job.JobService;

/**
 * 看门狗持久任务 Service（仅 SDK / AAR 模式使用，Manifest 由 EGK AAR 自动合并）。
 *
 * 进程被杀或设备重启后由 JobScheduler 拉起，重新启动保活前台服务并重置闹钟心跳。
 * 在 LSPosed 模式下该组件无法注册进目标 App，因此只依赖 AlarmManager 心跳。
 */
public final class EgkWatchdogJobService extends JobService {
    @Override
    public boolean onStartJob(JobParameters params) {
        try {
            Egk.log("EgkWatchdogJobService onStartJob");
            EgkConfig cfg = Egk.config();
            if (cfg != null && Egk.isEnabled()) {
                EgkController.start(this);
                EgkWatchdog.arm(this);
            } else if (cfg != null) {
                EgkWatchdog.disarm(this);
            }
        } catch (Throwable t) {
            Egk.log("EgkWatchdogJobService onStartJob error", t);
        }
        jobFinished(params, false);
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return Egk.isEnabled();
    }
}