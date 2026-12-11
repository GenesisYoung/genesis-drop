package com.genesis_young.genesis_drop.user.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.genesis_young.genesis_drop.common.ClientInfo;
import com.genesis_young.genesis_drop.common.RateLimiter;
import com.genesis_young.genesis_drop.user.dto.PairingDtos.ApprovePairingRequest;
import com.genesis_young.genesis_drop.user.dto.PairingDtos.ApprovePairingResponse;
import com.genesis_young.genesis_drop.user.dto.PairingDtos.ClaimPairingRequest;
import com.genesis_young.genesis_drop.user.dto.PairingDtos.ClaimPairingResponse;
import com.genesis_young.genesis_drop.user.dto.PairingDtos.CreatePairingRequest;
import com.genesis_young.genesis_drop.user.dto.PairingDtos.CreatePairingResponse;
import com.genesis_young.genesis_drop.user.dto.PairingDtos.PairingCodeRequest;
import com.genesis_young.genesis_drop.user.dto.PairingDtos.PairingLookupResponse;
import com.genesis_young.genesis_drop.user.security.AuthInterceptor;
import com.genesis_young.genesis_drop.user.security.AuthPrincipal;
import com.genesis_young.genesis_drop.user.service.PairingService;
import com.genesis_young.genesis_drop.user.webauthn.RpResolver;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Approve a new browser from a device that is already signed in. See {@link PairingService}. */
@RestController
@RequestMapping("/api/devices/pairing")
public class PairingController {

    private final PairingService pairingService;
    private final AuthInterceptor authInterceptor;
    private final RpResolver rpResolver;
    private final RateLimiter rateLimiter;

    public PairingController(PairingService pairingService, AuthInterceptor authInterceptor,
            RpResolver rpResolver, RateLimiter rateLimiter) {
        this.pairingService = pairingService;
        this.authInterceptor = authInterceptor;
        this.rpResolver = rpResolver;
        this.rateLimiter = rateLimiter;
    }

    /** New browser: request approval. Token optional (see PAIRING_ALLOW_ANONYMOUS). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreatePairingResponse create(HttpServletRequest request, @Valid @RequestBody CreatePairingRequest body) {
        ClientInfo client = ClientInfo.from(request);
        rateLimiter.check(RateLimiter.PAIRING_CREATE_IP, client.ipAddress());
        AuthPrincipal principal = authInterceptor.authenticateOptional(request);
        return pairingService.create(principal, body.device(), rpResolver.allowedOrigin(request), client);
    }

    /** New browser: poll for the result (202 while pending, 410 when denied/expired). */
    @PostMapping("/claim")
    public ResponseEntity<ClaimPairingResponse> claim(HttpServletRequest request,
            @Valid @RequestBody ClaimPairingRequest body) {
        rateLimiter.check(RateLimiter.PAIRING_CLAIM_IP, ClientInfo.from(request).ipAddress());
        ClaimPairingResponse response = pairingService.claim(body);
        HttpStatus status = switch (response.status()) {
            case "approved" -> HttpStatus.OK;
            case "pending" -> HttpStatus.ACCEPTED;
            default -> HttpStatus.GONE;
        };
        return ResponseEntity.status(status).body(response);
    }

    /** Approving device: show what is asking to be approved, plus the passkey options to confirm. */
    @PostMapping("/lookup")
    public PairingLookupResponse lookup(HttpServletRequest request, @Valid @RequestBody PairingCodeRequest body) {
        AuthPrincipal principal = limited(request);
        return pairingService.lookup(principal, body.code(), rpResolver.resolve(request));
    }

    @PostMapping("/approve")
    public ApprovePairingResponse approve(HttpServletRequest request,
            @Valid @RequestBody ApprovePairingRequest body) {
        AuthPrincipal principal = limited(request);
        return pairingService.approve(principal, body, ClientInfo.from(request));
    }

    @PostMapping("/deny")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deny(HttpServletRequest request, @Valid @RequestBody PairingCodeRequest body) {
        AuthPrincipal principal = limited(request);
        pairingService.deny(principal, body.code(), ClientInfo.from(request));
    }

    private AuthPrincipal limited(HttpServletRequest request) {
        AuthPrincipal principal = AuthInterceptor.requirePrincipal(request);
        rateLimiter.check(RateLimiter.PAIRING_LOOKUP_USER, String.valueOf(principal.userId()));
        rateLimiter.check(RateLimiter.PAIRING_LOOKUP_IP, ClientInfo.from(request).ipAddress());
        return principal;
    }
}
