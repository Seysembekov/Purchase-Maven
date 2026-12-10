package identity.auth;

import identity.persistence.RefreshTokenEntity;
import identity.persistence.RefreshTokenRepository;
import identity.persistence.UserEntity;
import identity.persistence.UserRepository;
import identity.persistence.UserRole;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService {
    public static final long ACCESS_TOKEN_SECONDS = 900;
    private static final int MAX_BCRYPT_PASSWORD_BYTES = 72;

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder jwtEncoder;
    private final JwtDecoder refreshJwtDecoder;
    private final String issuer;
    private final long refreshTokenDays;

    public AuthService(UserRepository userRepository,
                       RefreshTokenRepository refreshTokenRepository,
                       PasswordEncoder passwordEncoder,
                       JwtEncoder jwtEncoder,
                       @org.springframework.beans.factory.annotation.Qualifier("refreshJwtDecoder") JwtDecoder refreshJwtDecoder,
                       @Value("${app.jwt.issuer}") String issuer,
                       @Value("${app.auth.refresh-token-days:7}") long refreshTokenDays) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtEncoder = jwtEncoder;
        this.refreshJwtDecoder = refreshJwtDecoder;
        this.issuer = issuer;
        if (refreshTokenDays < 1 || refreshTokenDays > 365) {
            throw new IllegalStateException("app.auth.refresh-token-days must be between 1 and 365");
        }
        this.refreshTokenDays = refreshTokenDays;
    }

    @Transactional
    public TokenPair register(String username, String rawPassword) {
        UserEntity user = createEntity(username, rawPassword, UserRole.REQUESTER);
        return issueTokens(user);
    }

    @Transactional
    public UserSummary createUser(String username, String rawPassword, String role) {
        UserRole parsedRole = parseRole(role);
        UserEntity user = createEntity(username, rawPassword, parsedRole);
        return toSummary(user);
    }

    @Transactional(readOnly = true)
    public UserSummary getUser(UUID id) {
        UserEntity user = userRepository.findById(id).orElseThrow(UserNotFoundException::new);
        return toSummary(user);
    }

    @Transactional
    public UserSummary ensureBootstrapManager(String username, String rawPassword) {
        if (userRepository.existsByRole(UserRole.MANAGER)) {
            return null;
        }
        UserEntity user = createEntity(username, rawPassword, UserRole.MANAGER);
        return toSummary(user);
    }

    @Transactional
    public TokenPair login(String username, String rawPassword) {
        String canonicalUsername = username == null ? "" : username.trim();
        if (!isPasswordLengthAllowed(rawPassword)) {
            throw invalidCredentials();
        }

        UserEntity user = userRepository.findByUsername(canonicalUsername)
                .orElseThrow(AuthService::invalidCredentials);
        if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            throw invalidCredentials();
        }
        return issueTokens(user);
    }

    @Transactional
    public TokenPair refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank() || rawRefreshToken.length() > 4096) {
            throw invalidCredentials();
        }

        Jwt refreshJwt;
        try {
            refreshJwt = refreshJwtDecoder.decode(rawRefreshToken);
        } catch (JwtException ex) {
            throw invalidCredentials();
        }
        if (!"refresh".equals(refreshJwt.getClaimAsString("token_type"))
                || refreshJwt.getSubject() == null || refreshJwt.getSubject().isBlank()) {
            throw invalidCredentials();
        }

        RefreshTokenEntity storedToken = refreshTokenRepository.findByTokenHashForUpdate(hash(rawRefreshToken))
                .orElseThrow(AuthService::invalidCredentials);
        UserEntity user = storedToken.getUser();
        String tokenUserId = refreshJwt.getClaimAsString("user_id");
        if (storedToken.isRevoked()
                || !storedToken.getExpiresAt().isAfter(OffsetDateTime.now(ZoneOffset.UTC))
                || !user.getUsername().equals(refreshJwt.getSubject())
                || (tokenUserId != null && !user.getId().toString().equals(tokenUserId))) {
            throw invalidCredentials();
        }

        storedToken.revoke();
        return issueTokens(user);
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank() || rawRefreshToken.length() > 4096) {
            return;
        }
        refreshTokenRepository.findByTokenHashForUpdate(hash(rawRefreshToken))
                .ifPresent(RefreshTokenEntity::revoke);
    }

    private UserEntity createEntity(String username, String rawPassword, UserRole role) {
        String canonicalUsername = validateUsername(username);
        validatePassword(rawPassword);
        if (userRepository.existsByUsername(canonicalUsername)) {
            throw new UsernameAlreadyExistsException();
        }

        UserEntity user = new UserEntity(canonicalUsername, passwordEncoder.encode(rawPassword), role);

        return userRepository.saveAndFlush(user);
    }

    private TokenPair issueTokens(UserEntity user) {
        Instant now = Instant.now();
        Instant accessExpiresAt = now.plusSeconds(ACCESS_TOKEN_SECONDS);
        Instant refreshExpiresAt = now.plusSeconds(refreshTokenDays * 86_400);
        String accessToken = createJwt(user, "access", now, accessExpiresAt);
        String refreshToken = createJwt(user, "refresh", now, refreshExpiresAt);

        refreshTokenRepository.save(new RefreshTokenEntity(
                user,
                hash(refreshToken),
                OffsetDateTime.ofInstant(refreshExpiresAt, ZoneOffset.UTC)));
        return new TokenPair(accessToken, refreshToken);
    }

    private String createJwt(UserEntity user, String tokenType, Instant issuedAt, Instant expiresAt) {
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(issuer)

                .subject(user.getUsername())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .id(UUID.randomUUID().toString())
                .claim("token_type", tokenType)

                .claim("user_id", user.getId().toString())
                .claim("username", user.getUsername());

        if ("access".equals(tokenType)) {
            claims.claim("roles", List.of(user.getRole().name()));
        }

        return jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims.build())).getTokenValue();
    }

    private static String validateUsername(String username) {
        String value = username == null ? "" : username.trim();
        if (!value.matches("[A-Za-z0-9._-]{3,32}")) {
            throw new IllegalArgumentException("username must contain 3-32 letters, digits, dots, underscores or hyphens");
        }
        return value;
    }

    private static void validatePassword(String rawPassword) {
        if (!isPasswordLengthAllowed(rawPassword)) {
            throw new IllegalArgumentException("password must be at least 8 characters and at most 72 UTF-8 bytes");
        }
    }

    private static boolean isPasswordLengthAllowed(String rawPassword) {
        return rawPassword != null
                && rawPassword.length() >= 8
                && rawPassword.getBytes(StandardCharsets.UTF_8).length <= MAX_BCRYPT_PASSWORD_BYTES;
    }

    private static UserRole parseRole(String role) {
        if (role == null || role.isBlank()) {
            throw new IllegalArgumentException("role is required");
        }
        try {
            return UserRole.valueOf(role.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("role must be REQUESTER or MANAGER");
        }
    }

    private static UserSummary toSummary(UserEntity user) {
        return new UserSummary(user.getId(), user.getUsername(), user.getRole(), user.getCreatedAt());
    }

    private static BadCredentialsException invalidCredentials() {
        return new BadCredentialsException("Invalid username, password or refresh token");
    }

    private static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
