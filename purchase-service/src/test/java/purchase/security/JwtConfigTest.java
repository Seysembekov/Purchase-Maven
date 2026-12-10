package purchase.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtConfigTest {

    @Test
    void rejectsRefreshTokensAtJwtValidationStage() {
        Instant now = Instant.now();
        Jwt refreshToken = Jwt.withTokenValue("test-token")
                .header("alg", "HS256")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(60))
                .claim("token_type", "refresh")
                .build();

        assertTrue(JwtConfig.accessTokenTypeValidator().validate(refreshToken).hasErrors());
    }

    @Test
    void acceptsAccessTokensAtJwtValidationStage() {
        Instant now = Instant.now();
        Jwt accessToken = Jwt.withTokenValue("test-token")
                .header("alg", "HS256")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(60))
                .claim("token_type", "access")
                .build();

        assertTrue(JwtConfig.accessTokenTypeValidator().validate(accessToken).getErrors().isEmpty());
    }
}
