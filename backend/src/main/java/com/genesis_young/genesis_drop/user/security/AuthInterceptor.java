package com.genesis_young.genesis_drop.user.security;

import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import com.genesis_young.genesis_drop.user.entity.User;
import com.genesis_young.genesis_drop.user.exception.AuthenticationException;
import com.genesis_young.genesis_drop.user.service.AuthenticationService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Requires a valid bearer token and exposes the caller as an {@link AuthPrincipal}. */
@Component
public class AuthInterceptor implements HandlerInterceptor {
    public static final String PRINCIPAL_ATTR = "gd.principal";
    private static final String BEARER_PREFIX = "Bearer ";

    private final AuthenticationService authenticationService;

    public AuthInterceptor(AuthenticationService authenticationService) {
        this.authenticationService = authenticationService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String token = bearerToken(request);
        if (token == null) {
            throw new AuthenticationException("Missing bearer token");
        }
        request.setAttribute(PRINCIPAL_ATTR, authenticationService.authenticate(token));
        return true;
    }

    /** For endpoints outside the interceptor that accept, but do not require, a token. */
    public AuthPrincipal authenticateOptional(HttpServletRequest request) {
        String token = bearerToken(request);
        return token == null ? null : authenticationService.authenticate(token);
    }

    private static String bearerToken(HttpServletRequest request) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.startsWith(BEARER_PREFIX)) {
            return null;
        }
        String token = authorization.substring(BEARER_PREFIX.length()).trim();
        return token.isEmpty() ? null : token;
    }

    public static AuthPrincipal requirePrincipal(HttpServletRequest request) {
        Object value = request.getAttribute(PRINCIPAL_ATTR);
        if (!(value instanceof AuthPrincipal principal)) {
            throw new AuthenticationException("Missing authenticated user");
        }
        return principal;
    }

    public static User requireUser(HttpServletRequest request) {
        return requirePrincipal(request).user();
    }
}
