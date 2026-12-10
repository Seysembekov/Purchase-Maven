package identity.auth;

import identity.persistence.RefreshTokenEntity;
import identity.persistence.RefreshTokenRepository;
import identity.persistence.UserEntity;
import identity.persistence.UserRepository;
import identity.persistence.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    @Mock UserRepository userRepository;
    @Mock RefreshTokenRepository refreshTokenRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtEncoder jwtEncoder;
    @Mock JwtDecoder refreshJwtDecoder;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, refreshTokenRepository, passwordEncoder,
                jwtEncoder, refreshJwtDecoder, "purchase-management", 7);
        AtomicInteger sequence = new AtomicInteger();
        lenient().when(jwtEncoder.encode(any())).thenAnswer(invocation -> {
            int number = sequence.incrementAndGet();
            return Jwt.withTokenValue("signed-token-" + number)
                    .header("alg", "HS256")
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(900))
                    .build();
        });
        lenient().when(passwordEncoder.encode(anyString())).thenReturn("{bcrypt}$2a$10$test-hash-value");
    }

    @Test
    void registerCreatesRequesterAndIssuesPurchaseCompatibleTokens() {
        when(userRepository.existsByUsername("alice")).thenReturn(false);
        when(userRepository.saveAndFlush(any(UserEntity.class))).thenAnswer(invocation -> {
            UserEntity user = invocation.getArgument(0);
            ReflectionTestUtils.setField(user, "id", UUID.fromString("550e8400-e29b-41d4-a716-446655440000"));
            return user;
        });

        TokenPair tokens = authService.register("alice", "a-strong-password");

        assertThat(tokens.accessToken()).isEqualTo("signed-token-1");
        assertThat(tokens.refreshToken()).isEqualTo("signed-token-2");
        ArgumentCaptor<JwtEncoderParameters> captor = ArgumentCaptor.forClass(JwtEncoderParameters.class);
        verify(jwtEncoder, times(2)).encode(captor.capture());
        var accessClaims = captor.getAllValues().get(0).getClaims();
        assertThat(accessClaims.getClaims().get("iss"))
                .isEqualTo("purchase-management");
        assertThat(accessClaims.getSubject()).isEqualTo("alice");
        assertThat(accessClaims.getClaims().get("token_type")).isEqualTo("access");
        assertThat(accessClaims.getClaims().get("user_id")).isEqualTo("550e8400-e29b-41d4-a716-446655440000");
        assertThat(accessClaims.getClaims().get("roles")).isEqualTo(java.util.List.of("REQUESTER"));
        verify(refreshTokenRepository).save(any(RefreshTokenEntity.class));
    }

    @Test
    void refreshRevokesPreviousTokenAndIssuesANewPair() throws Exception {
        UUID userId = UUID.randomUUID();
        UserEntity user = new UserEntity("alice", "{bcrypt}hash", UserRole.REQUESTER);
        ReflectionTestUtils.setField(user, "id", userId);
        String rawRefreshToken = "old.refresh.token";
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(rawRefreshToken.getBytes(StandardCharsets.UTF_8)));
        RefreshTokenEntity stored = new RefreshTokenEntity(user, hash,
                OffsetDateTime.now(ZoneOffset.UTC).plusDays(2));
        when(refreshJwtDecoder.decode(rawRefreshToken)).thenReturn(Jwt.withTokenValue(rawRefreshToken)
                .header("alg", "HS256")
                .subject("alice")
                .claim("token_type", "refresh")
                .claim("user_id", userId.toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build());
        when(refreshTokenRepository.findByTokenHashForUpdate(hash)).thenReturn(Optional.of(stored));

        TokenPair rotated = authService.refresh(rawRefreshToken);

        assertThat(rotated.accessToken()).isEqualTo("signed-token-1");
        assertThat(rotated.refreshToken()).isEqualTo("signed-token-2");
        assertThat(stored.isRevoked()).isTrue();
        verify(refreshTokenRepository).save(any(RefreshTokenEntity.class));
    }

    @Test
    void refreshAcceptsLegacyRefreshJwtWithoutUserIdClaim() throws Exception {
        UserEntity user = new UserEntity("alice", "{bcrypt}hash", UserRole.REQUESTER);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        String raw = "legacy-refresh-token";
        String hash = sha256(raw);
        RefreshTokenEntity stored = new RefreshTokenEntity(user, hash,
                OffsetDateTime.now(ZoneOffset.UTC).plusDays(1));
        when(refreshJwtDecoder.decode(raw)).thenReturn(Jwt.withTokenValue(raw)
                .header("alg", "HS256")
                .subject("alice")
                .claim("token_type", "refresh")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build());
        when(refreshTokenRepository.findByTokenHashForUpdate(hash)).thenReturn(Optional.of(stored));

        TokenPair rotated = authService.refresh(raw);

        assertThat(rotated.accessToken()).isEqualTo("signed-token-1");
        assertThat(stored.isRevoked()).isTrue();
    }

    @Test
    void refreshRejectsReplayedToken() {
        String raw = "already-used-refresh-token";
        String hash = sha256(raw);
        UserEntity user = new UserEntity("alice", "{bcrypt}hash", UserRole.REQUESTER);
        RefreshTokenEntity stored = new RefreshTokenEntity(user, hash,
                OffsetDateTime.now(ZoneOffset.UTC).plusDays(1));
        stored.revoke();
        when(refreshJwtDecoder.decode(raw)).thenReturn(Jwt.withTokenValue(raw)
                .header("alg", "HS256")
                .subject("alice")
                .claim("token_type", "refresh")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build());
        when(refreshTokenRepository.findByTokenHashForUpdate(hash)).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> authService.refresh(raw)).isInstanceOf(BadCredentialsException.class);
        verify(jwtEncoder, never()).encode(any());
    }

    @Test
    void loginReturnsSameAuthenticationErrorForUnknownUser() {
        when(userRepository.findByUsername("missing")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> authService.login("missing", "some-password"))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void registrationRejectsPasswordBeyondBcryptUtf8Limit() {
        String tooLong = "é".repeat(37); 
        assertThatThrownBy(() -> authService.register("alice", tooLong))
                .isInstanceOf(IllegalArgumentException.class);
        verify(userRepository, never()).saveAndFlush(any());
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
