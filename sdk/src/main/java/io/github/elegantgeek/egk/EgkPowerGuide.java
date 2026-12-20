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
 * ColorOS 优先的系统设置引导：电池后台行为、自启动、最近任务加锁。
 *
 * 第三方 ROM 改过设置路径，所以每步同时给出 ColorOS 文字路径；能跳转就跳转，
 * 失败时回落到应用详情页，由宿主把路径展示给用户。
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

    /** 固定三步；不依赖 Context，方便设置页直接渲染。 */
    public static List<Step> steps() {
        List<Step> list = new ArrayList<Step>();
        list.add(new Step("battery",
                "允许后台运行 / 关闭省电优化",
                "设置 → 电池 → 省电设置 → 应用耗电管理 → 本应用 → 完全允许后台行为",
                "ColorOS 已把「允许后台行为」和「省电优化」合并；部分 14/15 版本路径为"
                        + " 设置 → 电池 → 应用电池管理 → 允许后台活动。"));
        list.add(new Step("autostart",
                "允许自启动",
                "手机管家 → 自启动管理 → 本应用 → 允许自启动",
                "部分版本在 设置 → 应用 → 自启动；打开后 ColorOS 的应用速冻通常也会失效。"));
        list.add(new Step("recents",
                "最近任务加锁",
                "多任务界面 → 下拉本应用卡片 → 加锁",
                "锁定后不会被最近任务的一键清理带走。"));
        return Collections.unmodifiableList(list);
    }

    /** 打开指定引导：0 电池 / 1 自启动 / 2 最近任务（无跳转，返回 false，由宿主展示路径）。 */
    public static boolean openStep(Context context, int step) {
        if (context == null) return false;
        if (step == STEP_BATTERY) return openBatterySettings(context);
        if (step == STEP_AUTO_START) return openAutoStartSettings(context);
        return false;
    }

    /** 打开系统电池优化列表（无权限门槛），失败回落到应用详情。 */
    public static boolean openBatterySettings(Context context) {
        if (context == null) return false;
        try {
            Intent i = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
            if (tryStart(context, i)) return true;
        } catch (Throwable ignored) {
        }
        return openAppDetails(context);
    }

    /** 优先尝试 ColorOS / OPPO 自启动管理页；失败回落到应用详情。 */
    public static boolean openAutoStartSettings(Context context) {
        if (context == null) return false;
        String[][] candidates = {
                {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"},
                {"com.oplus.safecenter", "com.oplus.safecenter.startupapp.StartupAppListActivity"},
                {"com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"},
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