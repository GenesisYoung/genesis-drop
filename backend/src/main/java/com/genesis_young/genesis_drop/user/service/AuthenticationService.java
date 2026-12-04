package com.genesis_young.genesis_drop.user.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.genesis_young.genesis_drop.user.dto.AuthResponse;
import com.genesis_young.genesis_drop.user.dto.LoginRequest;
import com.genesis_young.genesis_drop.user.dto.RegisterRequest;
import com.genesis_young.genesis_drop.user.dto.UserResponse;
import com.genesis_young.genesis_drop.user.entity.User;
import com.genesis_young.genesis_drop.user.exception.AuthenticationException;
import com.genesis_young.genesis_drop.user.exception.UsernameAlreadyExistsException;
import com.genesis_young.genesis_drop.user.repository.PasskeyCredentialRepository;
import com.genesis_young.genesis_drop.user.repository.UserRepository;
import com.genesis_young.genesis_drop.user.security.JwtService;
import com.genesis_young.genesis_drop.user.security.JwtService.IssuedToken;

@Service
public class AuthenticationService {
    private static final String BAD_CREDENTIALS = "Invalid username or password";

    private final UserRepository userRepository;
    private final PasskeyCredentialRepository passkeyCredentialRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthenticationService(UserRepository userRepository,
            PasskeyCredentialRepository passkeyCredentialRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.userRepository = userRepository;
        this.passkeyCredentialRepository = passkeyCredentialRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    /**
     * Creates a new account and returns a token so the client is signed in
     * immediately. A passkey must still be registered before the account can be used.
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
        return toAuthResponse(user, true, null);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByUsername(request.username().trim())
                .orElseThrow(() -> new AuthenticationException(BAD_CREDENTIALS));
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new AuthenticationException(BAD_CREDENTIALS);
        }
        // Device binding always happens through a passkey ceremony on this browser.
        return toAuthResponse(user, true, null);
    }

    @Transactional(readOnly = true)
    public User authenticate(String token) {
        Long userId = jwtService.verify(token);
        return userRepository.findById(userId)
                .orElseThrow(() -> new AuthenticationException("Invalid or expired token"));
    }

    @Transactional(readOnly = true)
    public UserResponse toUserResponse(User user) {
        return UserResponse.from(user, passkeyCredentialRepository.existsByUserId(user.getId()));
    }

    public AuthResponse toAuthResponse(User user, boolean passkeyRequired, String deviceId) {
        IssuedToken issued = jwtService.issue(user);
        return AuthResponse.bearer(
                issued.token(),
                issued.expiresAt(),
                toUserResponse(user),
                passkeyRequired,
                deviceId);
    }
}
