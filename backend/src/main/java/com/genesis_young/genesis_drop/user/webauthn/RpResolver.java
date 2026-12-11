package com.genesis_young.genesis_drop.user.webauthn;

import java.net.URI;
import java.util.Set;

import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import com.genesis_young.genesis_drop.config.WebAuthnProperties;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Decides which relying party (RP ID) and origin a WebAuthn ceremony uses.
 *
 * <p>The origin comes from the browser's {@code Origin} header (or {@code Referer})
 * and must be in the configured allow-list ({@code WEBAUTHN_ORIGINS}); anything else
 * is rejected. {@code X-Forwarded-*} headers are not consulted. With
 * {@code rp-id: auto} the RP ID is the host of that allow-listed origin, so
 * production and localhost development both work without pinning.
 */
@Component
public class RpResolver {
    private final WebAuthnProperties properties;

    public RpResolver(WebAuthnProperties properties) {
        this.properties = properties;
    }

    public CeremonyContext resolve(HttpServletRequest request) {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin == null || origin.isBlank() || "null".equals(origin)) {
            origin = request.getHeader(HttpHeaders.REFERER);
        }
        return resolveContext(origin);
    }

    /**
     * @param requestOrigin the browser origin (a full URL such as a Referer is reduced to its origin)
     * @throws OriginNotAllowedException if the origin is not allow-listed
     */
    public CeremonyContext resolveContext(String requestOrigin) {
        Set<String> allowed = properties.originSet();
        String origin = normalizeOrigin(requestOrigin);
        if (origin == null) {
            // Non-browser client without Origin/Referer: fall back to the primary origin.
            origin = allowed.stream().findFirst().orElseThrow(() -> new OriginNotAllowedException("(none)"));
        }
        if (!allowed.contains(origin)) {
            throw new OriginNotAllowedException(origin);
        }
        String host = URI.create(origin).getHost();
        String configured = properties.rpId() == null ? "" : properties.rpId().trim();
        boolean useOriginHost = configured.isEmpty()
                || "auto".equalsIgnoreCase(configured)
                || ("localhost".equalsIgnoreCase(configured) && !isLocal(host));
        String rpId = useOriginHost ? host : configured;
        return new CeremonyContext(rpId, origin);
    }

    /** The allow-listed origin of this request, for building links (e.g. the pairing QR code). */
    public String allowedOrigin(HttpServletRequest request) {
        return resolve(request).origin();
    }

    private static boolean isLocal(String host) {
        return "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host);
    }

    static String normalizeOrigin(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(value.trim());
            if (uri.getScheme() == null || uri.getHost() == null) {
                return null;
            }
            String scheme = uri.getScheme().toLowerCase();
            StringBuilder origin = new StringBuilder().append(scheme).append("://").append(uri.getHost().toLowerCase());
            int port = uri.getPort();
            if (port > 0 && !(port == 443 && "https".equals(scheme)) && !(port == 80 && "http".equals(scheme))) {
                origin.append(':').append(port);
            }
            return origin.toString();
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
