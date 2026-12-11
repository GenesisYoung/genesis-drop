package com.genesis_young.genesis_drop.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.genesis_young.genesis_drop.user.security.AuthInterceptor;
import com.genesis_young.genesis_drop.user.security.DeviceProofInterceptor;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    /** Reachable without a token (some accept one optionally). */
    static final String[] PUBLIC_PATHS = {
            "/api/auth/login",
            "/api/auth/register",
            "/api/webauthn/login",
            "/api/webauthn/login/options",
            "/api/devices/pairing",
            "/api/devices/pairing/claim",
    };

    private final AuthInterceptor authInterceptor;
    private final DeviceProofInterceptor deviceProofInterceptor;
    private final WebAuthnProperties webAuthnProperties;

    public WebConfig(AuthInterceptor authInterceptor, DeviceProofInterceptor deviceProofInterceptor,
            WebAuthnProperties webAuthnProperties) {
        this.authInterceptor = authInterceptor;
        this.deviceProofInterceptor = deviceProofInterceptor;
        this.webAuthnProperties = webAuthnProperties;
    }

    /**
     * In production the SPA is same-origin (nginx proxies /api), so CORS only matters
     * for the configured origins. Previously this allowed any origin with credentials.
     * Auth uses a bearer header, not cookies, so credentials are not allowed.
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(webAuthnProperties.originSet().toArray(String[]::new))
                .allowedMethods("GET", "POST", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("Authorization", "Content-Type", DeviceProofInterceptor.HEADER)
                .allowCredentials(false)
                .maxAge(600);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns(PUBLIC_PATHS);
        registry.addInterceptor(deviceProofInterceptor)
                .addPathPatterns("/api/**");
    }
}
