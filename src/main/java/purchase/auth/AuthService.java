
package purchase.auth;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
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
import purchase.persistence.RefreshTokenEntity;
import purchase.persistence.UserEntity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuthService {

    public static final long ACCESS_TOKEN_SECONDS = 900;

    private final EntityManager entityManager;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder jwtEncoder;
    private final JwtDecoder jwtDecoder;
    private final String issuer;
    private final long refreshTokenDays;

    public AuthService(
            EntityManager entityManager,
            PasswordEncoder passwordEncoder,
            JwtEncoder jwtEncoder,
            JwtDecoder jwtDecoder,
            @Value("${app.jwt.issuer}") String issuer,
            @Value("${app.auth.refresh-token-days:7}") long refreshTokenDays
    ) {
        this.entityManager = entityManager;
        this.passwordEncoder = passwordEncoder;
        this.jwtEncoder = jwtEncoder;
        this.jwtDecoder = jwtDecoder;
        this.issuer = issuer;
        this.refreshTokenDays = refreshTokenDays;
    }

    @Transactional
    public TokenPair register(String username, String password) {
        String name = validateUsername(username);
        validatePassword(password);
        if (usernameExists(name)) {
            throw new UsernameAlreadyExistsException();
        }
        UserEntity user = new UserEntity(name, passwordEncoder.encode(password));
        entityManager.persist(user);

        return issueTokens(user);
    }

    @Transactional
    public TokenPair login(String username, String password) {
        String name = username == null ? "" : username.trim();
        if (password == null ||
                password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw invalidCredentials();
        }
        UserEntity user = findUser(name)
                .orElseThrow(AuthService::invalidCredentials);
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw invalidCredentials();
        }
        return issueTokens(user);
    }

    @Transactional
    public TokenPair refresh(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw invalidCredentials();
        }
        Jwt refreshJwt;
        try {
            refreshJwt = jwtDecoder.decode(rawToken);
        } catch (JwtException ex) {
            throw invalidCredentials();
        }
        if (!"refresh".equals(refreshJwt.getClaimAsString("token_type"))) {
            throw invalidCredentials();
        }
        String username = refreshJwt.getSubject();
        RefreshTokenEntity oldToken = findRefreshTokenForUpdate(hash(rawToken))
                .orElseThrow(AuthService::invalidCredentials);
        if (oldToken.isRevoked()
                || !oldToken.getExpiresAt().isAfter(OffsetDateTime.now())
                || !oldToken.getUser().getUsername().equals(username)) {
            throw invalidCredentials();
        }
        oldToken.revoke();

        return issueTokens(oldToken.getUser());
    }

    @Transactional
    public void logout(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }

        findRefreshTokenForUpdate(hash(rawToken))
                .ifPresent(RefreshTokenEntity::revoke);
    }

    private TokenPair issueTokens(UserEntity user) {
        Instant now = Instant.now();
        Instant accessExpiresAt = now.plusSeconds(ACCESS_TOKEN_SECONDS);
        Instant refreshExpiresAt = now.plusSeconds(refreshTokenDays * 86400);
        String accessToken = createJwt(
                user,
                "access",
                now,
                accessExpiresAt
        );
        String refreshToken = createJwt(user, "refresh", now, refreshExpiresAt);
        entityManager.persist(new RefreshTokenEntity(
                user,
                hash(refreshToken),
                OffsetDateTime.ofInstant(refreshExpiresAt, java.time.ZoneOffset.UTC)
        ));
        return new TokenPair(accessToken, refreshToken);
    }
    private String createJwt(UserEntity user, String tokenType, Instant issuedAt, Instant expiresAt) {
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(user.getUsername())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .id(UUID.randomUUID().toString())
                .claim("token_type", tokenType);
        if ("access".equals(tokenType)) {
            claims.claim("roles", List.of(user.getRole()));
        }

        return jwtEncoder.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build())).getTokenValue();
    }
    private Optional<UserEntity> findUser(String username) {
        return entityManager.createQuery(
                        "select u from UserEntity u where u.username = :username",
                        UserEntity.class
                )
                .setParameter("username", username)
                .getResultList()
                .stream()
                .findFirst();
    }
    private boolean usernameExists(String username) {
        Long count = entityManager.createQuery(
                        "select count(u) from UserEntity u where u.username = :username",
                        Long.class
                )
                .setParameter("username", username)
                .getSingleResult();
        return count > 0;
    }
    private Optional<RefreshTokenEntity> findRefreshTokenForUpdate(String tokenHash) {
        return entityManager.createQuery(
                        "select t from RefreshTokenEntity t where t.tokenHash = :tokenHash",
                        RefreshTokenEntity.class
                )
                .setParameter("tokenHash", tokenHash)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList()
                .stream()
                .findFirst();
    }

    private static String validateUsername(String username) {
        String name = username == null ? "" : username.trim();

        if (!name.matches("[A-Za-z0-9._-]{3,32}")) {
            throw new IllegalArgumentException("Invalid username");
        }

        return name;
    }

    private static void validatePassword(String password) {
        if (password == null
                || password.length() < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException(
                    "Password must be at least 8 characters and at most 72 UTF-8 bytes"
            );
        }
    }

    private static BadCredentialsException invalidCredentials() {
        return new BadCredentialsException(
                "Invalid username, password or refresh token"
        );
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

    public record TokenPair(String accessToken, String refreshToken) {
    }

    public static class UsernameAlreadyExistsException extends RuntimeException {
    }
}
