package com.genesis_young.genesis_drop.common;

import org.springframework.http.HttpHeaders;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Who is calling, for rate limiting and the audit log. {@code remoteAddr} is the
 * real client address because server.forward-headers-strategy=native makes Tomcat
 * honour X-Forwarded-For from internal proxies (nginx on the Docker network) only.
 */
public record ClientInfo(String ipAddress, String userAgent) {

    public static ClientInfo from(HttpServletRequest request) {
        String ua = request.getHeader(HttpHeaders.USER_AGENT);
        return new ClientInfo(truncate(request.getRemoteAddr(), 64), truncate(ua, 255));
    }

    public static ClientInfo none() {
        return new ClientInfo(null, null);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
