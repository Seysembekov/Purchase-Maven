package identity.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

@Configuration
public class JwtConfig {

    @Bean
    public SecretKey jwtSecretKey(@Value("${app.jwt.secret}") String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("app.jwt.secret must contain at least 32 UTF-8 bytes");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
        return new org.springframework.security.oauth2.jwt.NimbusJwtEncoder(
                new ImmutableSecret<>(jwtSecretKey));
    }

    @Bean
    @Qualifier("accessJwtDecoder")
    public JwtDecoder accessJwtDecoder(SecretKey jwtSecretKey,
                                       @Value("${app.jwt.issuer}") String issuer) {
        NimbusJwtDecoder decoder = baseDecoder(jwtSecretKey);
        decoder.setJwtValidator(new org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer), accessTokenTypeValidator()));
        return decoder;
    }

    @Bean
    @Qualifier("refreshJwtDecoder")
    public JwtDecoder refreshJwtDecoder(SecretKey jwtSecretKey,
                                        @Value("${app.jwt.issuer}") String issuer) {
        NimbusJwtDecoder decoder = baseDecoder(jwtSecretKey);
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
        return decoder;
    }

    private static NimbusJwtDecoder baseDecoder(SecretKey key) {
        return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    }

    static OAuth2TokenValidator<Jwt> accessTokenTypeValidator() {
        return jwt -> {
            if (!"access".equals(jwt.getClaimAsString("token_type"))) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "access token required", null));
            }
            if (jwt.getSubject() == null || jwt.getSubject().isBlank()) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "token subject is required", null));
            }
            Object rolesClaim = jwt.getClaims().get("roles");
            if (!(rolesClaim instanceof java.util.Collection<?> roles) || roles.size() != 1
                    || roles.stream().anyMatch(role -> !(role instanceof String)
                    || (!"REQUESTER".equals(role) && !"MANAGER".equals(role)))) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "token roles are invalid", null));
            }
            String userId = jwt.getClaimAsString("user_id");
            if (userId != null) {
                try {
                    java.util.UUID.fromString(userId);
                } catch (IllegalArgumentException ex) {
                    return OAuth2TokenValidatorResult.failure(
                            new OAuth2Error("invalid_token", "user_id must be a UUID", null));
                }
            }
            return OAuth2TokenValidatorResult.success();
        };
    }
}
