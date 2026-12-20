package io.github.elegantgeek.egk;

/** EgkBackoff 纯 JVM 单测（不依赖 Android 运行时）。 */
public class EgkBackoffTest {
    private static void eq(long expected, long actual, String msg) {
        if (expected != actual) throw new AssertionError(msg + ": expected=" + expected + " actual=" + actual);
    }

    public static void main(String[] args) {
        EgkBackoff b = new EgkBackoff(2000L, 60000L);
        eq(2000L, b.currentMs(), "initial");
        eq(4000L, b.nextDelayMs(), "double 1");
        eq(8000L, b.nextDelayMs(), "double 2");
        eq(16000L, b.nextDelayMs(), "double 3");
        eq(32000L, b.nextDelayMs(), "double 4");
        eq(60000L, b.nextDelayMs(), "clamp 1");
        eq(60000L, b.nextDelayMs(), "clamp 2");
        b.reset();
        eq(2000L, b.currentMs(), "reset");

        EgkBackoff r = new EgkBackoff(800L, 60000L);
        eq(800L, r.currentMs(), "restart initial");
        eq(1600L, r.nextDelayMs(), "restart 1");
        eq(3200L, r.nextDelayMs(), "restart 2");

        EgkBackoff degenerate = new EgkBackoff(60000L, 2000L);
        eq(60000L, degenerate.baseMs(), "max promoted to base");
        eq(60000L, degenerate.currentMs(), "degenerate current");

        EgkBackoff huge = new EgkBackoff(Long.MAX_VALUE / 2L + 2L, Long.MAX_VALUE);
        eq(Long.MAX_VALUE, huge.nextDelayMs(), "huge backoff overflow clamps to max");

        System.out.println("EgkBackoffTest OK");
    }
}