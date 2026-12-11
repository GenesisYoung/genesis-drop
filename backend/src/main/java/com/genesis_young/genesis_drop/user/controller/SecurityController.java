package com.genesis_young.genesis_drop.user.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.genesis_young.genesis_drop.common.ClientInfo;
import com.genesis_young.genesis_drop.common.RateLimiter;
import com.genesis_young.genesis_drop.user.dto.AuditEventResponse;
import com.genesis_young.genesis_drop.user.dto.DeviceDtos.DeviceSessionResponse;
import com.genesis_young.genesis_drop.user.dto.RecoveryDtos.RecoveryCodesResponse;
import com.genesis_young.genesis_drop.user.dto.RecoveryDtos.RecoveryStatusResponse;
import com.genesis_young.genesis_drop.user.dto.RecoveryDtos.RedeemRecoveryCodeRequest;
import com.genesis_young.genesis_drop.user.security.AuthInterceptor;
import com.genesis_young.genesis_drop.user.security.AuthPrincipal;
import com.genesis_young.genesis_drop.user.service.AccountPolicy;
import com.genesis_young.genesis_drop.user.service.AuditService;
import com.genesis_young.genesis_drop.user.service.RecoveryCodeService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Recovery codes, the security event log and account policy flags for the UI. */
@RestController
@RequestMapping("/api/security")
public class SecurityController {

    /** What the Security settings view needs to show warnings. */
    public record SecuritySummary(boolean allowPasswordEnrollment, long recoveryCodesRemaining) {
    }

    private final RecoveryCodeService recoveryCodeService;
    private final AuditService auditService;
    private final AccountPolicy accountPolicy;
    private final RateLimiter rateLimiter;

    public SecurityController(RecoveryCodeService recoveryCodeService, AuditService auditService,
            AccountPolicy accountPolicy, RateLimiter rateLimiter) {
        this.recoveryCodeService = recoveryCodeService;
        this.auditService = auditService;
        this.accountPolicy = accountPolicy;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/summary")
    public SecuritySummary summary(HttpServletRequest request) {
        Long userId = AuthInterceptor.requirePrincipal(request).userId();
        return new SecuritySummary(accountPolicy.allowPasswordEnrollment(), accountPolicy.remainingRecoveryCodes(userId));
    }

    @GetMapping("/events")
    public List<AuditEventResponse> events(HttpServletRequest request) {
        return auditService.recent(AuthInterceptor.requirePrincipal(request).userId());
    }

    @GetMapping("/recovery-codes")
    public RecoveryStatusResponse recoveryStatus(HttpServletRequest request) {
        return recoveryCodeService.status(AuthInterceptor.requirePrincipal(request).userId());
    }

    /** Generate (or regenerate, invalidating the old ones). The codes are returned once. */
    @PostMapping("/recovery-codes")
    public RecoveryCodesResponse regenerate(HttpServletRequest request) {
        return recoveryCodeService.regenerate(AuthInterceptor.requirePrincipal(request), ClientInfo.from(request));
    }

    /** Password session + recovery code: bind this browser as a new device. */
    @PostMapping("/recovery-codes/redeem")
    public DeviceSessionResponse redeem(HttpServletRequest request,
            @Valid @RequestBody RedeemRecoveryCodeRequest body) {
        AuthPrincipal principal = AuthInterceptor.requirePrincipal(request);
        ClientInfo client = ClientInfo.from(request);
        rateLimiter.check(RateLimiter.RECOVERY_USER, String.valueOf(principal.userId()));
        rateLimiter.check(RateLimiter.RECOVERY_IP, client.ipAddress());
        return recoveryCodeService.redeem(principal, body.code(), body.device(), client);
    }
}
