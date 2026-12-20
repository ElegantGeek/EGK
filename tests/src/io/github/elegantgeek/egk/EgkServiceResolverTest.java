package io.github.elegantgeek.egk;

/** EgkServiceResolver 自动挑选宿主前台服务的纯 JVM 测试。 */
public class EgkServiceResolverTest {
    private static void eq(String expected, String actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(msg + ": expected=" + expected + " actual=" + actual);
        }
    }

    private static void eq(int expected, int actual, String msg) {
        if (expected != actual) {
            throw new AssertionError(msg + ": expected=" + expected + " actual=" + actual);
        }
    }

    public static void main(String[] args) {
        eq(null, EgkServiceResolver.pick(null, null), "null names");
        eq(null, EgkServiceResolver.pick(new String[0], new int[0]), "empty names");
        eq(null, EgkServiceResolver.pick(new String[]{null, " "}, new int[]{1, 1}), "blank names");

        // specialUse 最优先，其次 dataSync，再其他 FGS、普通 Service
        eq("a.Special", EgkServiceResolver.pick(
                new String[]{"a.Plain", "a.Data", "a.Special", "a.Other"},
                new int[]{0, 1, EgkConfig.FGS_TYPE_SPECIAL_USE, 8}), "specialUse wins");
        eq("a.Data", EgkServiceResolver.pick(
                new String[]{"a.Plain", "a.Data", "a.Other"},
                new int[]{0, 1, 16}), "dataSync second");
        eq("a.Other", EgkServiceResolver.pick(
                new String[]{"a.Plain", "a.Other"},
                new int[]{0, 64}), "other fgs third");
        eq("a.A", EgkServiceResolver.pick(
                new String[]{"a.C", "a.Plain", "a.A"},
                new int[]{0, 0, 0}), "plain fallback alphabetical");
        eq("a.B", EgkServiceResolver.pick(
                new String[]{"a.C", "a.B"}, new int[]{1, 1}), "tie alphabetical");

        eq(1, EgkServiceResolver.rank("x", EgkConfig.FGS_TYPE_SPECIAL_USE), "specialUse rank");
        eq(2, EgkServiceResolver.rank("x", 1), "dataSync rank");
        eq(4, EgkServiceResolver.rank("x", 8), "other fgs rank");
        eq(5, EgkServiceResolver.rank("x", 0), "plain rank");

        eq(EgkKeepAliveService.class.getName(), EgkServiceResolver.pick(
                new String[]{"a.Special", EgkKeepAliveService.class.getName()},
                new int[]{EgkConfig.FGS_TYPE_SPECIAL_USE, 0}), "built-in first");
        eq(0, EgkServiceResolver.rank(EgkKeepAliveService.class.getName(), 0), "built-in rank 0");

        eq(EgkServiceResolver.RANK_UNAVAILABLE,
                EgkServiceResolver.rank(EgkWatchdogJobService.class.getName(), 0), "job service excluded");
        eq("a.Http", EgkServiceResolver.pick(
                new String[]{EgkWatchdogJobService.class.getName(), "a.Http"},
                new int[]{0, 0}), "job service skipped");

        eq("a.Plain", EgkServiceResolver.pick(new String[]{"a.Plain"}, new int[0]),
                "short types array");

        System.out.println("EgkServiceResolverTest OK");
    }
}