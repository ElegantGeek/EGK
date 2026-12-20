package io.github.elegantgeek.egk;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;
import java.util.Locale;

/**
 * 局域网地址选择工具（从 WPSNoteMcp 的 McpJsInterface.firstLanIpv4 提取）。
 *
 * 通知正文默认只需要一个「可直接连接」的地址：优先真实 Wi-Fi / 有线网卡 IPv4，
 * 隧道 / VPN（tun / wg / tailscale / easytier 等）仅作兜底，没有可用地址时返回空串。
 */
public final class EgkLanAddress {
    private EgkLanAddress() {
    }

    /** 返回当前首选的局域网 IPv4 地址；没有可用地址时返回空串。 */
    public static String firstLanIpv4() {
        String best = "";
        int bestScore = Integer.MAX_VALUE;
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            if (ifaces == null) return "";
            while (ifaces.hasMoreElements()) {
                NetworkInterface ni = ifaces.nextElement();
                if (ni == null || !ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName() == null ? "" : ni.getName().toLowerCase(Locale.US);
                boolean tunnel = isTunnelInterface(name, ni);
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (!(a instanceof Inet4Address)) continue;
                    if (a.isLoopbackAddress()) continue;
                    boolean siteLocal = a.isSiteLocalAddress();
                    boolean cgnat = isCarrierGradeNat(a);
                    if (!siteLocal && !cgnat) continue;
                    int score;
                    if (tunnel) {
                        score = 30;
                    } else if (name.startsWith("wlan") || name.startsWith("wifi")
                            || name.startsWith("swlan") || name.startsWith("ap")
                            || name.startsWith("eth") || name.startsWith("en")
                            || name.startsWith("wlp")) {
                        score = 0;
                    } else if (siteLocal) {
                        score = 10;
                    } else {
                        score = 20;
                    }
                    String ip = a.getHostAddress();
                    if (ip == null || ip.isEmpty()) continue;
                    if (score < bestScore || (score == bestScore && ip.compareTo(best) < 0)) {
                        bestScore = score;
                        best = ip;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return best;
    }

    /**
     * 按「局域网优先，否则回环」规则拼出 HTTP 地址。
     *
     * @param port     端口
     * @param path     以 "/" 开头的路径，例如 "/mcp"
     */
    public static String endpointOrDefault(int port, String path) {
        String p = path == null ? "" : path;
        String ip = firstLanIpv4();
        if (ip.isEmpty()) ip = "127.0.0.1";
        return "http://" + ip + ":" + port + p;
    }

    private static boolean isTunnelInterface(String lowerName, NetworkInterface ni) {
        if (lowerName.startsWith("tun") || lowerName.startsWith("utun")
                || lowerName.startsWith("tap") || lowerName.startsWith("ppp")
                || lowerName.startsWith("wg") || lowerName.startsWith("tailscale")
                || lowerName.startsWith("easytier") || lowerName.contains("vpn")) {
            return true;
        }
        try {
            return ni != null && ni.isVirtual();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 100.64.0.0/10（CGNAT），EasyTier 等自定义网段常用，也纳入可用地址。 */
    private static boolean isCarrierGradeNat(InetAddress a) {
        try {
            byte[] b = a.getAddress();
            if (b == null || b.length != 4) return false;
            int first = b[0] & 0xFF;
            int second = b[1] & 0xFF;
            return first == 100 && second >= 64 && second <= 127;
        } catch (Throwable t) {
            return false;
        }
    }
}