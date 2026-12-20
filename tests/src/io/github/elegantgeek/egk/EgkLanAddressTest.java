package io.github.elegantgeek.egk;

/** EgkLanAddress 纯 JVM 测试。 */
public class EgkLanAddressTest {
    public static void main(String[] args) {
        String ep = EgkLanAddress.endpointOrDefault(8766, "/mcp");
        if (!ep.startsWith("http://") || !ep.endsWith(":8766/mcp")) {
            throw new AssertionError("unexpected endpoint: " + ep);
        }
        String local = EgkLanAddress.endpointOrDefault(1, null);
        if (!local.startsWith("http://") || !local.endsWith(":1")) {
            throw new AssertionError("unexpected endpoint: " + local);
        }
        System.out.println("EgkLanAddressTest OK (" + ep + ")");
    }
}