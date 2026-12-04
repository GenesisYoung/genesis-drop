package com.genesis_young.genesis_drop.user.security;

import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import com.genesis_young.genesis_drop.user.entity.User;
import com.genesis_young.genesis_drop.user.exception.AuthenticationException;
import com.genesis_young.genesis_drop.user.service.AuthenticationService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class AuthInterceptor implements HandlerInterceptor {
    public static final String CURRENT_USER_ATTR = "currentUser";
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
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.startsWith(BEARER_PREFIX)) {
            throw new AuthenticationException("Missing bearer token");
        }
        String token = authorization.substring(BEARER_PREFIX.length()).trim();
        User user = authenticationService.authenticate(token);
        request.setAttribute(CURRENT_USER_ATTR, user);
        return true;
    }

    public static User requireUser(HttpServletRequest request) {
        Object value = request.getAttribute(CURRENT_USER_ATTR);
        if (!(value instanceof User user)) {
            throw new AuthenticationException("Missing authenticated user");
        }
        return user;
    }
}
