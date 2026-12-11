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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.genesis_young.genesis_drop.common.ClientInfo;
import com.genesis_young.genesis_drop.common.RateLimiter;
import com.genesis_young.genesis_drop.user.dto.DeviceDtos.DeviceChallengeRequest;
import com.genesis_young.genesis_drop.user.dto.DeviceDtos.DeviceChallengeResponse;
import com.genesis_young.genesis_drop.user.dto.DeviceDtos.DeviceSessionResponse;
import com.genesis_young.genesis_drop.user.dto.DeviceDtos.RenameDeviceRequest;
import com.genesis_young.genesis_drop.user.dto.DeviceResponse;
import com.genesis_young.genesis_drop.user.security.AuthInterceptor;
import com.genesis_young.genesis_drop.user.security.AuthPrincipal;
import com.genesis_young.genesis_drop.user.security.DeviceProofInterceptor;
import com.genesis_young.genesis_drop.user.security.RequireDeviceProof;
import com.genesis_young.genesis_drop.user.service.AuthenticationService;
import com.genesis_young.genesis_drop.user.service.DeviceProofService;
import com.genesis_young.genesis_drop.user.service.DeviceService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/devices")
public class DeviceController {

    private final DeviceService deviceService;
    private final DeviceProofService deviceProofService;
    private final AuthenticationService authenticationService;
    private final RateLimiter rateLimiter;

    public DeviceController(DeviceService deviceService, DeviceProofService deviceProofService,
            AuthenticationService authenticationService, RateLimiter rateLimiter) {
        this.deviceService = deviceService;
        this.deviceProofService = deviceProofService;
        this.authenticationService = authenticationService;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping
    public List<DeviceResponse> list(HttpServletRequest request) {
        return deviceService.listForUser(AuthInterceptor.requirePrincipal(request).userId());
    }

    @PatchMapping("/{deviceId}")
    public DeviceResponse rename(HttpServletRequest request, @PathVariable String deviceId,
            @Valid @RequestBody RenameDeviceRequest body) {
        return deviceService.rename(AuthInterceptor.requirePrincipal(request).userId(), deviceId, body.deviceName(),
                ClientInfo.from(request));
    }

    /** Revoke a device. With revokeCredentials=true its linked passkeys are revoked too. */
    @DeleteMapping("/{deviceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(HttpServletRequest request, @PathVariable String deviceId,
            @RequestParam(defaultValue = "false") boolean revokeCredentials) {
        deviceService.revoke(AuthInterceptor.requirePrincipal(request).userId(), deviceId, revokeCredentials,
                ClientInfo.from(request));
    }

    /** Step 1 of a device proof: a single-use challenge for the device key to sign. */
    @PostMapping("/challenge")
    public DeviceChallengeResponse challenge(HttpServletRequest request,
            @Valid @RequestBody DeviceChallengeRequest body) {
        AuthPrincipal principal = AuthInterceptor.requirePrincipal(request);
        rateLimiter.check(RateLimiter.DEVICE_CHALLENGE_USER, String.valueOf(principal.userId()));
        return deviceProofService.issueChallenge(principal, body.deviceId());
    }

    /**
     * Attach this (already bound) browser to the session: after password/passkey login,
     * or to refresh a token before it expires. Requires a device proof, so only the
     * browser holding the device key gets a token carrying its device id.
     */
    @PostMapping("/resume")
    @RequireDeviceProof(requireBoundToken = false)
    public DeviceSessionResponse resume(HttpServletRequest request) {
        AuthPrincipal principal = AuthInterceptor.requirePrincipal(request);
        String deviceId = DeviceProofInterceptor.provenDeviceId(request);
        var device = deviceService.requireOwnedDevice(deviceId, principal.userId());
        return new DeviceSessionResponse(DeviceResponse.from(device),
                authenticationService.toAuthResponse(principal.user(), deviceId, principal.method()));
    }
}
