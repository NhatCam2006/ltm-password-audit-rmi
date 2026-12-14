package common;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

public final class NetworkUtils {
    private NetworkUtils() {}

    public static List<String> getLocalIPv4WithLabels() {
        List<String> preferred = new ArrayList<>();
        List<String> secondary = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface nif = ifaces.nextElement();
                if (!nif.isUp() || nif.isLoopback()) continue;
                String name = nif.getDisplayName() != null ? nif.getDisplayName() : nif.getName();
                String lower = name.toLowerCase();
                boolean isLowPriority = lower.contains("wsl") || lower.contains("docker")
                        || lower.contains("loopback");
                Enumeration<InetAddress> addrs = nif.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        String entry = addr.getHostAddress() + " (" + name + ")";
                        if (isLowPriority) secondary.add(entry);
                        else preferred.add(entry);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        List<String> all = new ArrayList<>(preferred);
        all.addAll(secondary);
        all.add("127.0.0.1 (Localhost)");
        return all;
    }

    public static String extractIp(String labelOrIp) {
        if (labelOrIp == null) return "127.0.0.1";
        String trimmed = labelOrIp.trim();
        int idx = trimmed.indexOf(' ');
        return idx > 0 ? trimmed.substring(0, idx) : trimmed;
    }
}
