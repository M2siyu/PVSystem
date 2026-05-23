package com.pvsystem.util;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Optional;

/**
 * 选取本机首个「私网 IPv4」主机名，用于在未显式配置播放地址时替代 localhost，
 * 便于局域网内其他机器访问 ZLM 的 HTTP/RTSP 等地址。
 * <p>会跳过常见虚拟/桥接网卡名称；多网卡或容器内网段与宿主机 LAN 不一致时，应显式配置 URL。
 */
public final class LanIpv4Resolver {

    private LanIpv4Resolver() {
    }

    /**
     * @return 例如 Optional.of("192.168.1.10")；无合适地址则 empty
     */
    public static Optional<String> firstPrivateIpv4Host() {
        try {
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            if (en == null) {
                return Optional.empty();
            }
            while (en.hasMoreElements()) {
                NetworkInterface ni = en.nextElement();
                if (ni == null || !ni.isUp() || ni.isLoopback()) {
                    continue;
                }
                if (skipInterfaceName(ni.getName())) {
                    continue;
                }
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                if (addrs == null) {
                    continue;
                }
                for (InetAddress a : Collections.list(addrs)) {
                    if (!(a instanceof Inet4Address) || a.isLoopbackAddress() || a.isLinkLocalAddress()) {
                        continue;
                    }
                    if (isPrivateIpv4((Inet4Address) a)) {
                        return Optional.of(a.getHostAddress());
                    }
                }
            }
        } catch (Exception ignored) {
            /* */
        }
        return Optional.empty();
    }

    private static boolean skipInterfaceName(String name) {
        if (name == null) {
            return true;
        }
        String n = name.toLowerCase();
        return n.equals("lo")
                || n.startsWith("docker")
                || n.startsWith("br-")
                || n.startsWith("veth")
                || n.startsWith("virbr");
    }

    private static boolean isPrivateIpv4(Inet4Address a) {
        byte[] b = a.getAddress();
        if (b.length != 4) {
            return false;
        }
        int b0 = b[0] & 0xff;
        int b1 = b[1] & 0xff;
        if (b0 == 10) {
            return true;
        }
        if (b0 == 172 && b1 >= 16 && b1 <= 31) {
            return true;
        }
        return b0 == 192 && b1 == 168;
    }
}
