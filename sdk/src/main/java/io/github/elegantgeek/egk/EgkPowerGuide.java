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
 * 所有 Android 系统的系统设置引导：电池后台行为、自启动、最近任务加锁。
 *
 * 系统白名单配置是所有系统的保活验证前置步骤，不是可选步骤；未完成前后台被冻结或请求超时
 * 不能判定为 EGK 失效。ColorOS 优先尝试跳转，其他系统回落应用详情并展示通用文字路径。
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
                "允许后台运行 / 关闭省电优化",
                "系统设置 → 电池 / 应用耗电管理 → 本应用 → 允许后台运行 / 不限制耗电"
                        + "（ColorOS：设置 → 电池 → 省电设置 → 应用耗电管理 → 本应用 → 完全允许后台行为）",
                "所有系统必须先完成本项：允许后台运行、电池优化设为不优化，并关闭省电/睡眠待机限制。"
                        + "入口名称因厂商而异，可在设置搜索「电池优化 / 后台运行」；"
                        + "未配置系统白名单前后台被冻结或请求超时，不代表 EGK 失效。"));
        list.add(new Step("autostart",
                "允许自启动",
                "系统设置 / 手机管家 → 自启动管理 → 本应用 → 允许自启动"
                        + "（ColorOS：手机管家 → 自启动管理）",
                "所有系统都必须允许自启动 / 后台启动；部分系统入口在 设置 → 应用 → 自启动，"
                        + "打开后 ColorOS 的应用速冻通常也会失效。"));
        list.add(new Step("recents",
                "最近任务加锁",
                "多任务 / 最近任务界面 → 下拉或长按本应用卡片 → 锁定 / 加锁",
                "所有系统都建议锁定最近任务卡片，防止被一键清理带走。"));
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

    /** 优先尝试 ColorOS / OPPO 自启动管理页；其他系统或失败时回落应用详情。 */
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