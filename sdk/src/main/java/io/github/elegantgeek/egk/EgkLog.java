package io.github.elegantgeek.egk;

import android.util.Log;

/**
 * 可替换的日志出口。默认写入 logcat（tag = Egk），可传入 SILENT 或宿主自己的日志实现。
 */
public interface EgkLog {

    void info(String message);

    void info(String message, Throwable t);

    /** 默认：Android logcat。 */
    EgkLog DEFAULT = new EgkLog() {
        private static final String TAG = "Egk";

        @Override
        public void info(String message) {
            try {
                Log.i(TAG, message);
            } catch (Throwable ignored) {
            }
        }

        @Override
        public void info(String message, Throwable t) {
            try {
                Log.e(TAG, message, t);
            } catch (Throwable ignored) {
            }
        }
    };

    /** 静默实现。 */
    EgkLog SILENT = new EgkLog() {
        @Override
        public void info(String message) {
        }

        @Override
        public void info(String message, Throwable t) {
        }
    };
}