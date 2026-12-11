package com.genesis_young.genesis_drop.user.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.genesis_young.genesis_drop.common.ClientInfo;
import com.genesis_young.genesis_drop.common.RateLimiter;
import com.genesis_young.genesis_drop.user.dto.CredentialResponse;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.AssertionOptionsResponse;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.FinishAssertionRequest;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.FinishRegistrationRequest;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.LoginOptionsRequest;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.PasskeyBoundResponse;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.RegistrationOptionsResponse;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.RenameCredentialRequest;
import com.genesis_young.genesis_drop.user.security.AuthInterceptor;
import com.genesis_young.genesis_drop.user.webauthn.CredentialService;
import com.genesis_young.genesis_drop.user.webauthn.PasskeyAuthenticationService;
import com.genesis_young.genesis_drop.user.webauthn.PasskeyRegistrationService;
import com.genesis_young.genesis_drop.user.webauthn.RpResolver;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/webauthn")
public class WebAuthnController {

    private final PasskeyRegistrationService registrationService;
    private final PasskeyAuthenticationService authenticationService;
    private final CredentialService credentialService;
    private final RpResolver rpResolver;
    private final RateLimiter rateLimiter;

    public WebAuthnController(
            PasskeyRegistrationService registrationService,
            PasskeyAuthenticationService authenticationService,
            CredentialService credentialService,
            RpResolver rpResolver,
            RateLimiter rateLimiter) {
        this.registrationService = registrationService;
        this.authenticationService = authenticationService;
        this.credentialService = credentialService;
        this.rpResolver = rpResolver;
        this.rateLimiter = rateLimiter;
    }

    /** Add a passkey: from the setup screen or, any time later, from Security settings. */
    @PostMapping("/register/options")
    public RegistrationOptionsResponse registrationOptions(HttpServletRequest request) {
        return registrationService.beginRegistration(AuthInterceptor.requirePrincipal(request),
                rpResolver.resolve(request));
    }

    @PostMapping("/register")
    public PasskeyBoundResponse register(HttpServletRequest request,
            @Valid @RequestBody FinishRegistrationRequest body) {
        return registrationService.finishRegistration(AuthInterceptor.requirePrincipal(request), body,
                ClientInfo.from(request));
    }

    /** "Use an existing passkey" on a signed-in browser. */
    @PostMapping("/assert/options")
    public AssertionOptionsResponse assertionOptions(HttpServletRequest request) {
        return authenticationService.beginForUser(AuthInterceptor.requirePrincipal(request),
                rpResolver.resolve(request));
    }

    @PostMapping("/assert")
    public PasskeyBoundResponse assertPasskey(HttpServletRequest request,
            @Valid @RequestBody FinishAssertionRequest body) {
        return authenticationService.finishForUser(AuthInterceptor.requirePrincipal(request), body,
                ClientInfo.from(request));
    }

    @PostMapping("/login/options")
    public AssertionOptionsResponse loginOptions(HttpServletRequest request,
            @Valid @RequestBody(required = false) LoginOptionsRequest body) {
        rateLimiter.check(RateLimiter.PASSKEY_LOGIN_IP, ClientInfo.from(request).ipAddress());
        return authenticationService.beginLogin(body == null ? null : body.username(), rpResolver.resolve(request));
    }

    @PostMapping("/login")
    public PasskeyBoundResponse login(HttpServletRequest request, @Valid @RequestBody FinishAssertionRequest body) {
        ClientInfo client = ClientInfo.from(request);
        rateLimiter.check(RateLimiter.PASSKEY_LOGIN_IP, client.ipAddress());
        return authenticationService.finishLogin(body, client);
    }

    @GetMapping("/credentials")
    public List<CredentialResponse> credentials(HttpServletRequest request) {
        return credentialService.list(AuthInterceptor.requirePrincipal(request).userId());
    }

    @PatchMapping("/credentials/{credentialId}")
    public CredentialResponse rename(HttpServletRequest request, @PathVariable String credentialId,
            @Valid @RequestBody RenameCredentialRequest body) {
        return credentialService.rename(AuthInterceptor.requirePrincipal(request).userId(), credentialId,
                body.label(), ClientInfo.from(request));
    }

    @DeleteMapping("/credentials/{credentialId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(HttpServletRequest request, @PathVariable String credentialId) {
        credentialService.revoke(AuthInterceptor.requirePrincipal(request).userId(), credentialId,
                ClientInfo.from(request));
    }
}
