package io.github.elegantgeek.egk;

/** EgkDiagnostics 快照与 toString 测试。 */
public class EgkDiagnosticsTest {
    public static void main(String[] args) {
        EgkDiagnostics d = new EgkDiagnostics(
                Egk.VERSION, true, true, true, true, true, true, true, false, true, true);
        String s = d.toString();
        String[] fields = {"version=" + Egk.VERSION, "enabled=true", "requested=true", "active=true",
                "serviceBound=true", "notificationOurs=true",
                "notificationsEnabled=true", "batteryOptimizationIgnored=true",
                "backgroundRestricted=false", "watchdogArmed=true", "screenInteractive=true"};
        for (String f : fields) {
            if (!s.contains(f)) throw new AssertionError("missing " + f + " in " + s);
        }
        if (d.backgroundRestricted || !d.watchdogArmed || !d.screenInteractive) {
            throw new AssertionError("diagnostic fields not stored");
        }
        System.out.println("EgkDiagnosticsTest OK");
    }
}