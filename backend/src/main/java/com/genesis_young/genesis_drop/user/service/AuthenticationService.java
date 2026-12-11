package com.genesis_young.genesis_drop.user.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.genesis_young.genesis_drop.common.ClientInfo;
import com.genesis_young.genesis_drop.user.dto.AuthResponse;
import com.genesis_young.genesis_drop.user.dto.LoginRequest;
import com.genesis_young.genesis_drop.user.dto.RegisterRequest;
import com.genesis_young.genesis_drop.user.dto.UserResponse;
import com.genesis_young.genesis_drop.user.entity.User;
import com.genesis_young.genesis_drop.user.exception.AuthenticationException;
import com.genesis_young.genesis_drop.user.exception.UsernameAlreadyExistsException;
import com.genesis_young.genesis_drop.user.repository.DeviceRepository;
import com.genesis_young.genesis_drop.user.repository.PasskeyCredentialRepository;
import com.genesis_young.genesis_drop.user.repository.UserRepository;
import com.genesis_young.genesis_drop.user.security.AuthMethod;
import com.genesis_young.genesis_drop.user.security.AuthPrincipal;
import com.genesis_young.genesis_drop.user.security.JwtService;
import com.genesis_young.genesis_drop.user.security.JwtService.IssuedToken;
import com.genesis_young.genesis_drop.user.security.JwtService.TokenClaims;

@Service
public class AuthenticationService {
    private static final String BAD_CREDENTIALS = "Invalid username or password";

    private final UserRepository userRepository;
    private final PasskeyCredentialRepository passkeyCredentialRepository;
    private final DeviceRepository deviceRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;
    /** Hash compared on unknown usernames so the response time does not reveal whether a user exists. */
    private final String dummyHash;

    public AuthenticationService(UserRepository userRepository,
            PasskeyCredentialRepository passkeyCredentialRepository,
            DeviceRepository deviceRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuditService auditService) {
        this.userRepository = userRepository;
        this.passkeyCredentialRepository = passkeyCredentialRepository;
        this.deviceRepository = deviceRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
        this.dummyHash = passwordEncoder.encode("genesis-drop-timing-equalizer");
    }

    /**
     * Creates a new account and returns a token so the client is signed in
     * immediately. The browser must still be bound to a device before it can be used.
     */
    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String username = request.username().trim();
        if (userRepository.existsByUsername(username)) {
            throw new UsernameAlreadyExistsException(username);
        }

        User user = User.builder()
                .username(username)
                .password(passwordEncoder.encode(request.password()))
                .build();
        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new UsernameAlreadyExistsException(username);
        }
        return toAuthResponse(user, null, AuthMethod.PASSWORD);
    }

    @Transactional
    public AuthResponse login(LoginRequest request, ClientInfo client) {
        User user = verifyPassword(request.username(), request.password());
        auditService.record(user.getId(), AuditService.Type.LOGIN_PASSWORD, null, null, client);
        // The device is attached afterwards: by device-key proof (POST /api/devices/resume)
        // on a known browser, or by binding this browser as a device.
        return toAuthResponse(user, null, AuthMethod.PASSWORD);
    }

    @Transactional(readOnly = true)
    public User verifyPassword(String username, String password) {
        User user = userRepository.findByUsername(username.trim()).orElse(null);
        if (user == null) {
            passwordEncoder.matches(password, dummyHash);
            throw new AuthenticationException(BAD_CREDENTIALS);
        }
        if (!passwordEncoder.matches(password, user.getPassword())) {
            throw new AuthenticationException(BAD_CREDENTIALS);
        }
        return user;
    }

    /**
     * Resolves a bearer token. A token bound to a device ("did") stops working as soon
     * as that device is revoked, so revocation takes effect before the token expires.
     */
    @Transactional(readOnly = true)
    public AuthPrincipal authenticate(String token) {
        TokenClaims claims = jwtService.verify(token);
        User user = userRepository.findById(claims.userId())
                .orElseThrow(() -> new AuthenticationException("Invalid or expired token"));
        if (claims.deviceId() != null
                && deviceRepository.findByIdAndUserIdAndRevokedAtIsNull(claims.deviceId(), user.getId()).isEmpty()) {
            throw new AuthenticationException("This device has been signed out or revoked");
        }
        return new AuthPrincipal(user, claims.deviceId(), claims.method());
    }

    @Transactional(readOnly = true)
    public UserResponse toUserResponse(User user) {
        return UserResponse.from(user, passkeyCredentialRepository.existsByUserId(user.getId()));
    }

    public AuthResponse toAuthResponse(User user, String deviceId, AuthMethod method) {
        IssuedToken issued = jwtService.issue(user, deviceId, method);
        return AuthResponse.bearer(issued.token(), issued.expiresAt(), toUserResponse(user), deviceId);
    }
}
