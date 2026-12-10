package identity.security;

import identity.config.JwtConfig;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwsHeader;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtCompatibilityTest {
    private static final String SECRET = "local-development-only-secret-change-me-32-bytes";

    @Test
    void accessTokensUsePurchaseServiceContract() {
        JwtConfig config = new JwtConfig();
        var key = config.jwtSecretKey(SECRET);
        JwtEncoder encoder = config.jwtEncoder(key);
        var decoder = config.accessJwtDecoder(key, "purchase-management");
        Instant now = Instant.now();
        String userId = UUID.randomUUID().toString();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("purchase-management")
                .subject("alice")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(900))
                .claim("token_type", "access")
                .claim("user_id", userId)
                .claim("username", "alice")
                .claim("roles", List.of("REQUESTER"))
                .build();
        String token = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

        var decoded = decoder.decode(token);
        assertThat(decoded.getSubject()).isEqualTo("alice");
        assertThat(decoded.getClaimAsString("user_id")).isEqualTo(userId);
        assertThat(decoded.getClaimAsString("token_type")).isEqualTo("access");
        assertThat(decoded.getClaimAsStringList("roles")).containsExactly("REQUESTER");
    }

    @Test
    void refreshTokenCannotAuthenticateAgainstPurchaseOrIdentityResourceEndpoints() {
        JwtConfig config = new JwtConfig();
        var key = config.jwtSecretKey(SECRET);
        JwtEncoder encoder = config.jwtEncoder(key);
        var accessDecoder = config.accessJwtDecoder(key, "purchase-management");
        Instant now = Instant.now();
        String token = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder()
                        .issuer("purchase-management")
                        .subject("alice")
                        .issuedAt(now)
                        .expiresAt(now.plusSeconds(3600))
                        .claim("token_type", "refresh")
                        .build())).getTokenValue();

        assertThatThrownBy(() -> accessDecoder.decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsWeakHmacSecret() {
        JwtConfig config = new JwtConfig();
        assertThatThrownBy(() -> config.jwtSecretKey("too-short"))
                .isInstanceOf(IllegalStateException.class);
    }
}
