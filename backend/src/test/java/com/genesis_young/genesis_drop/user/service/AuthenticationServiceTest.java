package com.genesis_young.genesis_drop.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.genesis_young.genesis_drop.user.dto.AuthResponse;
import com.genesis_young.genesis_drop.user.dto.LoginRequest;
import com.genesis_young.genesis_drop.user.dto.RegisterRequest;
import com.genesis_young.genesis_drop.user.entity.User;
import com.genesis_young.genesis_drop.user.exception.AuthenticationException;
import com.genesis_young.genesis_drop.user.exception.UsernameAlreadyExistsException;
import com.genesis_young.genesis_drop.common.ClientInfo;
import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.repository.DeviceRepository;
import com.genesis_young.genesis_drop.user.repository.PasskeyCredentialRepository;
import com.genesis_young.genesis_drop.user.repository.UserRepository;
import com.genesis_young.genesis_drop.user.security.AuthMethod;
import com.genesis_young.genesis_drop.user.security.AuthProperties;
import com.genesis_young.genesis_drop.user.security.JwtService;

class AuthenticationServiceTest {

    private static final String SECRET = "dGVzdC1zZWNyZXQtdGhhdC1pcy1kZWZpbml0ZWx5LWxvbmctZW5vdWdoLTEyMzQ=";

    private UserRepository repo;
    private PasskeyCredentialRepository passkeys;
    private DeviceRepository devices;
    private static final ClientInfo CLIENT = new ClientInfo("203.0.113.1", "test");
    private PasswordEncoder encoder;
    private JwtService jwt;
    private AuthenticationService service;

    @BeforeEach
    void setUp() {
        repo = Mockito.mock(UserRepository.class);
        passkeys = Mockito.mock(PasskeyCredentialRepository.class);
        devices = Mockito.mock(DeviceRepository.class);
        encoder = new BCryptPasswordEncoder(4);
        jwt = new JwtService(new AuthProperties(SECRET, Duration.ofHours(1)));
        service = new AuthenticationService(repo, passkeys, devices, encoder, jwt, Mockito.mock(AuditService.class));
    }

    private User stored(long id, String username, String rawPassword) {
        User u = User.builder()
                .id(id)
                .username(username)
                .password(encoder.encode(rawPassword))
                .build();
        return u;
    }

    @Test
    void registerHashesPasswordAndReturnsUsableToken() {
        when(repo.existsByUsername("alice")).thenReturn(false);
        when(repo.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(1L);
            return u;
        });

        AuthResponse res = service.register(new RegisterRequest("alice", "password123"));

        assertThat(res.user().username()).isEqualTo("alice");
        assertThat(res.tokenType()).isEqualTo("Bearer");
        assertThat(res.passkeyRequired()).isTrue();
        assertThat(res.deviceId()).isNull();
        assertThat(jwt.verify(res.accessToken()).userId()).isEqualTo(1L);
        assertThat(jwt.verify(res.accessToken()).deviceId()).isNull();
        verify(repo).saveAndFlush(Mockito.argThat(u -> !u.getPassword().equals("password123")
                && encoder.matches("password123", u.getPassword())));
    }

    @Test
    void registerRejectsDuplicateUsername() {
        when(repo.existsByUsername("alice")).thenReturn(true);

        assertThatThrownBy(() -> service.register(new RegisterRequest("alice", "password123")))
                .isInstanceOf(UsernameAlreadyExistsException.class);
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void loginSucceedsWithCorrectPassword() {
        when(repo.findByUsername("bob")).thenReturn(Optional.of(stored(7L, "bob", "s3cretpass")));

        AuthResponse res = service.login(new LoginRequest("bob", "s3cretpass"), CLIENT);

        assertThat(res.user().id()).isEqualTo(7L);
        assertThat(jwt.verify(res.accessToken()).userId()).isEqualTo(7L);
        assertThat(jwt.verify(res.accessToken()).method()).isEqualTo(AuthMethod.PASSWORD);
    }

    @Test
    void loginFailsWithWrongPasswordOrUnknownUser() {
        when(repo.findByUsername("bob")).thenReturn(Optional.of(stored(7L, "bob", "s3cretpass")));
        when(repo.findByUsername("nobody")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login(new LoginRequest("bob", "wrong"), CLIENT))
                .isInstanceOf(AuthenticationException.class)
                .hasMessage("Invalid username or password");
        assertThatThrownBy(() -> service.login(new LoginRequest("nobody", "whatever"), CLIENT))
                .isInstanceOf(AuthenticationException.class)
                .hasMessage("Invalid username or password");
    }

    @Test
    void authenticateResolvesUserAndRejectsBadTokens() {
        User bob = stored(7L, "bob", "s3cretpass");
        when(repo.findById(7L)).thenReturn(Optional.of(bob));
        String token = jwt.issue(bob, null, AuthMethod.PASSWORD).token();

        assertThat(service.authenticate(token).user()).isSameAs(bob);
        assertThatThrownBy(() -> service.authenticate(token + "x"))
                .isInstanceOf(AuthenticationException.class);
        assertThatThrownBy(() -> service.authenticate("garbage"))
                .isInstanceOf(AuthenticationException.class);
    }

    @Test
    void expiredTokenIsRejected() {
        JwtService shortLived = new JwtService(new AuthProperties(SECRET, Duration.ofSeconds(-1)));
        String token = shortLived.issue(stored(7L, "bob", "x"), null, AuthMethod.PASSWORD).token();

        assertThatThrownBy(() -> jwt.verify(token)).isInstanceOf(AuthenticationException.class);
    }

    @Test
    void deviceBoundTokenStopsWorkingOnceTheDeviceIsRevoked() {
        User bob = stored(7L, "bob", "s3cretpass");
        when(repo.findById(7L)).thenReturn(Optional.of(bob));
        String token = jwt.issue(bob, "dev-1", AuthMethod.PASSKEY).token();

        when(devices.findByIdAndUserIdAndRevokedAtIsNull("dev-1", 7L))
                .thenReturn(Optional.of(Device.builder().id("dev-1").userId(7L).build()));
        assertThat(service.authenticate(token).deviceId()).isEqualTo("dev-1");
        assertThat(service.authenticate(token).method()).isEqualTo(AuthMethod.PASSKEY);

        when(devices.findByIdAndUserIdAndRevokedAtIsNull("dev-1", 7L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.authenticate(token)).isInstanceOf(AuthenticationException.class);
    }
}
