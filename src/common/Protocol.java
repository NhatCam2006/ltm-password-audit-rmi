package common;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class Protocol {
    public static final int REGISTRY_PORT = 1099;
    public static final int COORDINATOR_PORT = 1100;
    public static final int DEFAULT_WORKER_PORT = 1201;
    public static final String SERVICE_NAME = "PasswordAuditCoordinator";
    public static final long HEARTBEAT_INTERVAL_MS = 1500L;
    public static final long WORKER_TIMEOUT_MS = 4000L;

    public static final String[][] DEMO_PASSWORDS = {
        {"1qaz@WSX", ""},
        {"qazwsx123", ""},
        {"nguyen", ""},
        {"anhyeuem", ""},
        {"VietNam@2026!", ""},
        {"Admin#1234", ""},
        {"Cam@2006", "Cam,2006"},
        {"vku_2026!", "vku,2026"},
        {"P@ssw0rd", ""},
        {"Adm1n!", ""}
    };

    private Protocol() {}

    public static String hashPassword(String plain, int iterations) {
        if (plain == null) return "";
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = plain.getBytes(StandardCharsets.UTF_8);
            int rounds = Math.max(1, iterations);
            for (int i = 0; i < rounds; i++) {
                bytes = md.digest(bytes);
            }
            return bytesToHex(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static String hashWithSalt(String plain, String salt) {
        return hashPassword((salt == null ? "" : salt) + ":" + (plain == null ? "" : plain), 1);
    }

    public static String bytesToHex(byte[] bytes) {
        char[] hex = new char[bytes.length * 2];
        final char[] digits = "0123456789abcdef".toCharArray();
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xFF;
            hex[i * 2] = digits[v >>> 4];
            hex[i * 2 + 1] = digits[v & 0x0F];
        }
        return new String(hex);
    }
}
