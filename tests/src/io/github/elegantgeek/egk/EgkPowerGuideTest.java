package io.github.elegantgeek.egk;

/** EgkPowerGuide.steps() 纯数据测试。 */
public class EgkPowerGuideTest {
    public static void main(String[] args) {
        java.util.List<EgkPowerGuide.Step> steps = EgkPowerGuide.steps();
        if (steps.size() != 3) throw new AssertionError("expect 3 steps, got " + steps.size());
        String[] keys = {"battery", "autostart", "recents"};
        for (int i = 0; i < keys.length; i++) {
            if (!keys[i].equals(steps.get(i).key)) throw new AssertionError("step " + i + " key");
            if (steps.get(i).title == null || steps.get(i).title.isEmpty())
                throw new AssertionError("empty title " + i);
            if (steps.get(i).path == null || !steps.get(i).path.contains("→"))
                throw new AssertionError("path missing arrow " + i);
            String text = steps.get(i).title + steps.get(i).path + steps.get(i).description;
            if (text.matches("(?s).*(ColorOS|OPPO|OnePlus|MIUI|HyperOS|EMUI|HarmonyOS|vivo|iQOO|Flyme|Samsung|三星).*"))
                throw new AssertionError("vendor-specific guide text at step " + i);
        }
        if (!steps.get(0).title.contains("后台运行")
                || !steps.get(0).path.contains("申请")
                || !steps.get(0).description.contains("所有系统")
                || !steps.get(0).description.contains("EGK 失效"))
            throw new AssertionError("battery guide must request background access generically");
        if (!steps.get(1).path.contains("应用详情")
                || !steps.get(1).description.contains("所有系统"))
            throw new AssertionError("autostart guide must fall back to app details");
        if (!steps.get(2).path.contains("加锁")) throw new AssertionError("recents lock path");
        if (!steps.get(2).description.contains("所有系统") || !steps.get(2).description.contains("必须"))
            throw new AssertionError("recents all-system prerequisite");
        System.out.println("EgkPowerGuideTest OK");
    }
}
