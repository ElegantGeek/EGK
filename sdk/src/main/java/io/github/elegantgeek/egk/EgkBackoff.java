package io.github.elegantgeek.egk;

/**
 * 指数退避计时器（无锁、单线程使用）。
 *
 * 规则与原 WPSNoteMcp 保活实现一致：当前值翻倍，夹在 [baseMs, maxMs] 区间内；
 * {@link #reset()} 回到 baseMs。
 */
public final class EgkBackoff {
    private final long baseMs;
    private final long maxMs;
    private long currentMs;

    public EgkBackoff(long baseMs, long maxMs) {
        if (baseMs <= 0L) baseMs = 1L;
        if (maxMs < baseMs) maxMs = baseMs;
        this.baseMs = baseMs;
        this.maxMs = maxMs;
        this.currentMs = baseMs;
    }

    public long baseMs() {
        return baseMs;
    }

    public long maxMs() {
        return maxMs;
    }

    public long currentMs() {
        return currentMs;
    }

    /** 失败一次：延迟翻倍（不超过 maxMs），返回新延迟。 */
    public long nextDelayMs() {
        if (currentMs >= maxMs) return currentMs;
        if (currentMs > maxMs / 2L) {
            currentMs = maxMs;
        } else {
            currentMs = Math.min(maxMs, Math.max(baseMs, currentMs * 2L));
        }
        return currentMs;
    }

    public void reset() {
        currentMs = baseMs;
    }
}