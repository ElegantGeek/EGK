# EGK consumer rules: keep SDK components declared in the AAR manifest so R8 does not remove
# the foreground service, watchdog job service, or boot receiver.
-keep class io.github.elegantgeek.egk.EgkKeepAliveService { *; }
-keep class io.github.elegantgeek.egk.EgkWatchdogJobService { *; }
-keep class io.github.elegantgeek.egk.EgkBootReceiver { *; }