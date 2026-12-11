package com.genesis_young.genesis_drop.user.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.genesis_young.genesis_drop.common.ClientInfo;
import com.genesis_young.genesis_drop.common.RateLimiter;
import com.genesis_young.genesis_drop.user.dto.AuthResponse;
import com.genesis_young.genesis_drop.user.dto.LoginRequest;
import com.genesis_young.genesis_drop.user.dto.RegisterRequest;
import com.genesis_young.genesis_drop.user.dto.UserResponse;
import com.genesis_young.genesis_drop.user.security.AuthInterceptor;
import com.genesis_young.genesis_drop.user.service.AuthenticationService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationService authenticationService;
    private final RateLimiter rateLimiter;

    public AuthController(AuthenticationService authenticationService, RateLimiter rateLimiter) {
        this.authenticationService = authenticationService;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(HttpServletRequest http, @Valid @RequestBody RegisterRequest request) {
        rateLimiter.check(RateLimiter.REGISTER_IP, ClientInfo.from(http).ipAddress());
        return authenticationService.register(request);
    }

    @PostMapping("/login")
    public AuthResponse login(HttpServletRequest http, @Valid @RequestBody LoginRequest request) {
        ClientInfo client = ClientInfo.from(http);
        rateLimiter.check(RateLimiter.LOGIN_IP, client.ipAddress());
        rateLimiter.check(RateLimiter.LOGIN_USERNAME, request.username().trim());
        return authenticationService.login(request, client);
    }

    @GetMapping("/me")
    public UserResponse me(HttpServletRequest request) {
        return authenticationService.toUserResponse(AuthInterceptor.requireUser(request));
    }
}
