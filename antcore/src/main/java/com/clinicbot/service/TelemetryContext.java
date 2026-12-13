package com.clinicbot.service;

import java.util.UUID;

/**
 * Per-request correlation for telemetry hops (antcore API + third-party calls).
 * Same messageId links API_REQ / API_RES rows for one inbound request.
 */
public final class TelemetryContext {

    private static final ThreadLocal<String> MESSAGE_ID = new ThreadLocal<String>();
    private static final ThreadLocal<String> DEVICE_IP = new ThreadLocal<String>();

    private TelemetryContext() {
    }

    public static String getOrCreateMessageId() {
        String id = MESSAGE_ID.get();
        if (id == null || id.isEmpty()) {
            id = newMessageId();
            MESSAGE_ID.set(id);
        }
        return id;
    }

    public static String peekMessageId() {
        return MESSAGE_ID.get();
    }

    public static void setMessageId(String messageId) {
        if (messageId == null || messageId.trim().isEmpty()) {
            MESSAGE_ID.remove();
        } else {
            MESSAGE_ID.set(messageId.trim());
        }
    }

    public static String peekDeviceIp() {
        return DEVICE_IP.get();
    }

    public static void setDeviceIp(String deviceIp) {
        if (deviceIp == null || deviceIp.trim().isEmpty()) {
            DEVICE_IP.remove();
        } else {
            DEVICE_IP.set(clipIp(deviceIp.trim()));
        }
    }

    public static void clear() {
        MESSAGE_ID.remove();
        DEVICE_IP.remove();
    }

    public static String newMessageId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    /** Prefer first X-Forwarded-For hop, else remoteAddr. */
    public static String resolveDeviceIp(String forwardedFor, String remoteAddr) {
        if (forwardedFor != null && !forwardedFor.trim().isEmpty()) {
            String first = forwardedFor.split(",")[0].trim();
            if (!first.isEmpty()) {
                return clipIp(first);
            }
        }
        if (remoteAddr == null || remoteAddr.trim().isEmpty()) {
            return null;
        }
        return clipIp(remoteAddr.trim());
    }

    private static String clipIp(String value) {
        return value.length() <= 64 ? value : value.substring(0, 64);
    }
}
