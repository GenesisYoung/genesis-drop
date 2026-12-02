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
import com.genesis_young.genesis_drop.user.repository.UserRepository;
import com.genesis_young.genesis_drop.user.security.JwtService;
import com.genesis_young.genesis_drop.user.security.JwtService.IssuedToken;

@Service
public class AuthenticationService {
    private static final String BAD_CREDENTIALS = "Invalid username or password";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthenticationService(UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    /**
     * Creates a new account and returns a token so the client is signed in
     * immediately.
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
            // Lost a race with a concurrent registration of the same name.
            throw new UsernameAlreadyExistsException(username);
        }
        return toAuthResponse(user);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByUsername(request.username().trim())
                .orElseThrow(() -> new AuthenticationException(BAD_CREDENTIALS));
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new AuthenticationException(BAD_CREDENTIALS);
        }
        return toAuthResponse(user);
    }

    /**
     * Resolves the user behind a bearer token; throws if the token is invalid or
     * the user is gone.
     */
    @Transactional(readOnly = true)
    public User authenticate(String token) {
        Long userId = jwtService.verify(token);
        return userRepository.findById(userId)
                .orElseThrow(() -> new AuthenticationException("Invalid or expired token"));
    }

    private AuthResponse toAuthResponse(User user) {
        IssuedToken issued = jwtService.issue(user);
        return AuthResponse.bearer(issued.token(), issued.expiresAt(), UserResponse.from(user));
    }
}
