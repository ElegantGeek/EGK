package io.github.elegantgeek.egk;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 所有 Android 系统通用的系统设置引导：允许后台运行（忽略电池优化）、允许自启动、最近任务加锁。
 *
 * 系统白名单配置是所有系统的保活验证前置步骤，不是可选步骤；未完成前后台被冻结或请求超时
 * 不能判定为 EGK 失效。引导文案不写厂商专属路径；自启动管理页只在代码内尽力尝试，找不到时
 * 统一回落应用详情。
 */
public final class EgkPowerGuide {
    public static final int STEP_BATTERY = 0;
    public static final int STEP_AUTO_START = 1;
    public static final int STEP_RECENT_LOCK = 2;

    private EgkPowerGuide() {
    }

    /** 一步系统引导。 */
    public static final class Step {
        public final String key;
        public final String title;
        public final String path;
        public final String description;

        Step(String key, String title, String path, String description) {
            this.key = key;
            this.title = title;
            this.path = path;
            this.description = description;
        }
    }

    /** 固定三步（适用所有系统）；不依赖 Context，方便设置页直接渲染。 */
    public static List<Step> steps() {
        List<Step> list = new ArrayList<Step>();
        list.add(new Step("battery",
                "允许后台运行",
                "点击「申请允许后台运行」→ 在系统弹窗中允许；"
                        + "若未弹出 → 设置 → 应用 → 本应用 → 电池 → 允许后台运行 / 不限制耗电",
                "所有系统都必须先完成本项：允许应用后台运行、电池优化设为不优化；"
                        + "未完成前不要测试保活，后台被冻结或请求超时不能判定 EGK 失效。"));
        list.add(new Step("autostart",
                "允许自启动",
                "点击「允许自启动」→ 优先打开系统自启动管理页；"
                        + "若没有独立入口 → 在应用详情中允许自启动 / 允许后台活动",
                "所有系统都必须允许自启动 / 后台启动；系统没有统一官方入口时，"
                        + "直接在当前应用的应用详情页里开启。"));
        list.add(new Step("recents",
                "最近任务加锁",
                "打开最近任务界面 → 长按或下拉本应用卡片 → 选择「锁定 / 加锁」",
                "所有系统都必须锁定最近任务卡片，防止被一键清理带走。"));
        return Collections.unmodifiableList(list);
    }

    /** 打开指定引导：0 后台运行 / 1 自启动 / 2 最近任务（无系统跳转，返回 false，由宿主展示路径）。 */
    public static boolean openStep(Context context, int step) {
        if (context == null) return false;
        if (step == STEP_BATTERY) return openBatterySettings(context);
        if (step == STEP_AUTO_START) return openAutoStartSettings(context);
        return false;
    }

    /**
     * 直接申请忽略电池优化：优先打开系统标准授权弹窗（需声明
     * {@code REQUEST_IGNORE_BATTERY_OPTIMIZATIONS}），失败回落电池优化列表，再回落应用详情。
     */
    public static boolean openBatterySettings(Context context) {
        if (context == null) return false;
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + context.getPackageName()));
            if (tryStart(context, i)) return true;
        } catch (Throwable ignored) {
        }
        try {
            Intent i = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
            if (tryStart(context, i)) return true;
        } catch (Throwable ignored) {
        }
        return openAppDetails(context);
    }

    /** 优先尝试系统自启动管理页；不可用或失败时回落应用详情。 */
    public static boolean openAutoStartSettings(Context context) {
        if (context == null) return false;
        String[][] candidates = {
                {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
                {"com.honor.systemmanager", "com.honor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"},
                {"com.oplus.safecenter", "com.oplus.safecenter.startupapp.StartupAppListActivity"},
                {"com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"},
                {"com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"},
                {"com.iqoo.secure", "com.iqoo.secure.safeguard.PurviewTabActivity"},
                {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
                {"com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity"},
        };
        for (String[] c : candidates) {
            try {
                Intent i = new Intent();
                i.setComponent(new ComponentName(c[0], c[1]));
                if (tryStart(context, i)) return true;
            } catch (Throwable ignored) {
            }
        }
        return openAppDetails(context);
    }

    /** 打开本应用的系统详情页。 */
    public static boolean openAppDetails(Context context) {
        if (context == null) return false;
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.parse("package:" + context.getPackageName()));
            return tryStart(context, i);
        } catch (Throwable t) {
            Egk.log("EgkPowerGuide openAppDetails failed", t);
            return false;
        }
    }

    private static boolean tryStart(Context context, Intent intent) {
        try {
            if (!(context instanceof Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            context.startActivity(intent);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
