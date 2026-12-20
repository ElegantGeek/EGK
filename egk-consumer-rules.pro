# EGK consumer rules: keep SDK components (declared in the AAR manifest), the Xposed adapter
# entry points, and runtime-resolved service class names if the host uses R8 minification.
-keep class io.github.elegantgeek.egk.EgkKeepAliveService { *; }
-keep class io.github.elegantgeek.egk.EgkWatchdogJobService { *; }
-keep class io.github.elegantgeek.egk.EgkBootReceiver { *; }
-keep class io.github.elegantgeek.egk.xposed.EgkXposed { *; }
-keep class io.github.elegantgeek.egk.xposed.EgkXposed$* { *; }
