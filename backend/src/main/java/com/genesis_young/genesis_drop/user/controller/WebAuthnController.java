package com.genesis_young.genesis_drop.user.controller;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.AssertionOptionsResponse;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.FinishAssertionRequest;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.FinishRegistrationRequest;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.PasskeyBoundResponse;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.RegistrationOptionsResponse;
import com.genesis_young.genesis_drop.user.entity.User;
import com.genesis_young.genesis_drop.user.security.AuthInterceptor;
import com.genesis_young.genesis_drop.user.service.PasskeyService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

@RestController
@RequestMapping("/api/webauthn")
public class WebAuthnController {

    public record UsernameRequest(@NotBlank String username) {
    }

    private final PasskeyService passkeyService;

    public WebAuthnController(PasskeyService passkeyService) {
        this.passkeyService = passkeyService;
    }

    @PostMapping("/register/options")
    public RegistrationOptionsResponse registrationOptions(HttpServletRequest request) {
        User user = AuthInterceptor.requireUser(request);
        return passkeyService.beginRegistration(user);
    }

    @PostMapping("/register")
    public PasskeyBoundResponse register(
            HttpServletRequest request,
            @Valid @RequestBody FinishRegistrationRequest body) {
        User user = AuthInterceptor.requireUser(request);
        return passkeyService.finishRegistration(user, body);
    }

    @PostMapping("/assert/options")
    public AssertionOptionsResponse assertionOptions(HttpServletRequest request) {
        User user = AuthInterceptor.requireUser(request);
        return passkeyService.beginAssertion(user);
    }

    @PostMapping("/assert")
    public PasskeyBoundResponse assertPasskey(
            HttpServletRequest request,
            @Valid @RequestBody FinishAssertionRequest body) {
        User user = AuthInterceptor.requireUser(request);
        return passkeyService.finishAssertion(user, body);
    }

    @PostMapping("/login/options")
    public AssertionOptionsResponse loginOptions(@Valid @RequestBody UsernameRequest body) {
        return passkeyService.beginAssertionForUsername(body.username());
    }

    @PostMapping("/login")
    public PasskeyBoundResponse login(@Valid @RequestBody FinishAssertionRequest body) {
        return passkeyService.finishAssertionLogin(body);
    }
}
