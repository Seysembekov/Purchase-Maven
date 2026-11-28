package purchase.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import purchase.persistence.AuthJpa;
import purchase.persistence.RefreshTokenEntity;
import purchase.persistence.UserEntity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;

@Service
public class AuthService {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AuthenticationManager authenticationManager;
    private final AuthJpa authJpa;
    private final TokenService tokenService;
    private final PasswordEncoder passwordEncoder;
    private final long refreshTokenDays;

    public AuthService(
            AuthenticationManager authenticationManager,
            AuthJpa authJpa,
            TokenService tokenService,
            PasswordEncoder passwordEncoder,
            @Value("${app.auth.refresh-token-days:7}") long refreshTokenDays
    ) {
        this.authenticationManager = authenticationManager;
        this.authJpa = authJpa;
        this.tokenService = tokenService;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokenDays = refreshTokenDays;
    }

    @Transactional
    public TokenPair register(String username, String password) {
        String normalized = username.trim();
        validateRegistration(normalized, password);

        if (authJpa.usernameExists(normalized)) {
            throw new UsernameAlreadyExistsException();
        }

        UserEntity user = authJpa.saveUser(
                new UserEntity(normalized, passwordEncoder.encode(password), "REQUESTER"));
        return createTokens(user);
    }

    @Transactional
    public TokenPair login(String username, String password) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(username.trim(), password));

        UserEntity user = authJpa.findUser(authentication.getName())
                .orElseThrow(() -> new BadCredentialsException("Invalid username or password"));
        return createTokens(user);
    }

    @Transactional
    public TokenPair refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new BadCredentialsException("Invalid refresh token");
        }

        RefreshTokenEntity oldToken = authJpa.findRefreshTokenForUpdate(hash(rawRefreshToken))
                .orElseThrow(() -> new BadCredentialsException("Invalid refresh token"));

        if (oldToken.isRevoked() || !oldToken.getExpiresAt().isAfter(OffsetDateTime.now())) {
            throw new BadCredentialsException("Invalid refresh token");
        }

        oldToken.revoke();
        return createTokens(oldToken.getUser());
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) return;

        authJpa.findRefreshTokenForUpdate(hash(rawRefreshToken))
                .ifPresent(RefreshTokenEntity::revoke);
    }

    private TokenPair createTokens(UserEntity user) {
        String rawRefreshToken = newRefreshToken();
        authJpa.saveRefreshToken(new RefreshTokenEntity(
                user,
                hash(rawRefreshToken),
                OffsetDateTime.now().plusDays(refreshTokenDays)
        ));

        String accessToken = tokenService.issueToken(user.getUsername(), user.getRole());
        return new TokenPair(accessToken, rawRefreshToken);
    }

    private static void validateRegistration(String username, String password) {
        if (username.length() < 3 || username.length() > 32
                || !username.matches("[A-Za-z0-9._-]+")) {
            throw new IllegalArgumentException("Username must be 3-32 characters: letters, digits, dot, underscore or hyphen");
        }
        if (password == null || password.length() < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Password must contain at least 8 characters and at most 72 UTF-8 bytes");
        }
    }

    private static String newRefreshToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    public record TokenPair(String accessToken, String refreshToken) { }

    public static class UsernameAlreadyExistsException extends RuntimeException {
        public UsernameAlreadyExistsException() {
            super("Username already exists");
        }
    }
}
