package io.github.elegantgeek.egk;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;

/**
 * 自动挑选可用的前台服务组件（LSPosed「零配置」通用模式使用）。
 *
 * 模块 APK 的 Service 不会合并进目标 App 的 Manifest，EGK 在 LSPosed 模式下必须复用
 * 目标 App 已声明的 FGS 组件。调用方不用再硬编码宿主类名：本类通过 PackageManager
 * 读取宿主 Manifest 的 service 列表并按适合保活的程度排序：
 * <ol>
 *   <li>EGK 内置 {@code EgkKeepAliveService}（仅 SDK/AAR 集成时存在）；</li>
 *   <li>声明了 {@code specialUse} 类型的前台服务（Android 14+ 本地常驻服务，无 dataSync 6h 超时）；</li>
 *   <li>声明了 {@code dataSync} 类型的前台服务；</li>
 *   <li>其他声明了任意 foregroundServiceType 的服务；</li>
 *   <li>普通 Service（type = 0，仅作兜底）。</li>
 * </ol>
 * 只挑选宿主主进程的 Service（排除 {@code :remote} 等独立进程与隔离进程），否则
 * 主进程里的 Hook 无法接管远端服务的 onStartCommand。
 * 同档按类名字典序取第一个，保证结果稳定。
 */
public final class EgkServiceResolver {
    /** 排序：内置保活服务（0）/ specialUse（1）/ dataSync（2）/ 其他 FGS（4）/ 普通 Service（5）/ 不可用（99）。 */
    public static final int RANK_UNAVAILABLE = 99;

    private EgkServiceResolver() {
    }

    /** 读取宿主 Manifest 并挑出最适合承载保活 FGS 的服务类名；找不到返回 null。 */
    public static String pickServiceClassName(Context context) {
        if (context == null) return null;
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null) return null;
            PackageInfo pi;
            if (Build.VERSION.SDK_INT >= 33) {
                pi = pm.getPackageInfo(context.getPackageName(),
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_SERVICES));
            } else {
                pi = pm.getPackageInfo(context.getPackageName(), PackageManager.GET_SERVICES);
            }
            ServiceInfo[] services = pi == null ? null : pi.services;
            if (services == null || services.length == 0) return null;
            String mainProcess = context.getPackageName();
            String[] names = new String[services.length];
            int[] types = new int[services.length];
            for (int i = 0; i < services.length; i++) {
                ServiceInfo s = services[i];
                if (s == null) {
                    names[i] = null;
                    types[i] = 0;
                    continue;
                }
                boolean enabled = s.enabled
                        && (s.applicationInfo == null || s.applicationInfo.enabled);
                boolean sameProcess = s.processName == null || mainProcess.equals(s.processName);
                names[i] = (enabled && sameProcess) ? s.name : null;
                // getForegroundServiceType() API 29 才有，低版本按 0（普通 Service）处理
                int fgsType = 0;
                if (Build.VERSION.SDK_INT >= 29) {
                    try {
                        fgsType = s.getForegroundServiceType();
                    } catch (Throwable ignored) {
                    }
                }
                types[i] = fgsType;
            }
            return pick(names, types);
        } catch (Throwable t) {
            Egk.log("EgkServiceResolver.pickServiceClassName failed", t);
            return null;
        }
    }

    /**
     * 纯逻辑挑选（无 Android 依赖，可单测）。
     *
     * @param classNames 服务类名数组（元素可为 null）
     * @param fgsTypes   与类名一一对应的 foregroundServiceType（API 29 以下传 0）
     * @return 选中的类名；没有可用服务时返回 null
     */
    public static String pick(String[] classNames, int[] fgsTypes) {
        if (classNames == null || classNames.length == 0) return null;
        String best = null;
        int bestRank = RANK_UNAVAILABLE;
        for (int i = 0; i < classNames.length; i++) {
            String name = classNames[i];
            if (name == null || name.trim().isEmpty()) continue;
            int type = (fgsTypes != null && i < fgsTypes.length) ? fgsTypes[i] : 0;
            int rank = rank(name, type);
            if (rank < bestRank || (rank == bestRank && best != null && name.compareTo(best) < 0)) {
                bestRank = rank;
                best = name;
            }
        }
        return best;
    }

    /** 单个候选服务的推荐等级（越小越好）。 */
    public static int rank(String className, int foregroundServiceType) {
        if (className == null || className.trim().isEmpty()) return RANK_UNAVAILABLE;
        // 看门狗 JobService 不是前台服务，不参与候选；内置保活服务永远优先。
        if (className.equals(EgkWatchdogJobService.class.getName())) return RANK_UNAVAILABLE;
        if (className.equals(EgkKeepAliveService.class.getName())) return 0;
        int type = foregroundServiceType;
        if ((type & EgkConfig.FGS_TYPE_SPECIAL_USE) != 0) return 1;
        if ((type & 1) != 0) return 2; // FOREGROUND_SERVICE_TYPE_DATA_SYNC = 1
        if (type != 0) return 4;
        return 5;
    }
}