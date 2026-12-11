package com.genesis_young.genesis_drop.user.security;

import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import com.genesis_young.genesis_drop.user.exception.AuthenticationException;
import com.genesis_young.genesis_drop.user.service.DeviceProofService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Enforces {@link RequireDeviceProof}. Runs after {@link AuthInterceptor}. */
@Component
public class DeviceProofInterceptor implements HandlerInterceptor {
    public static final String HEADER = "X-Device-Proof";
    private static final String PROVEN_DEVICE_ATTR = "gd.provenDeviceId";

    private final DeviceProofService deviceProofService;

    public DeviceProofInterceptor(DeviceProofService deviceProofService) {
        this.deviceProofService = deviceProofService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        RequireDeviceProof annotation = method.getMethodAnnotation(RequireDeviceProof.class);
        if (annotation == null) {
            return true;
        }
        AuthPrincipal principal = AuthInterceptor.requirePrincipal(request);
        if (annotation.requireBoundToken() && !principal.isDeviceBound()) {
            throw new AuthenticationException("This browser is not bound to a device yet");
        }
        String deviceId = deviceProofService.verify(principal, request.getHeader(HEADER));
        request.setAttribute(PROVEN_DEVICE_ATTR, deviceId);
        return true;
    }

    public static String provenDeviceId(HttpServletRequest request) {
        Object value = request.getAttribute(PROVEN_DEVICE_ATTR);
        if (!(value instanceof String deviceId)) {
            throw new AuthenticationException("Device proof required");
        }
        return deviceId;
    }
}
