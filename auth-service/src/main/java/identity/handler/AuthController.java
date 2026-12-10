package identity.handler;

import identity.auth.AuthService;
import identity.auth.TokenPair;
import identity.auth.UserSummary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService authService;
    private final boolean registrationEnabled;

    public AuthController(AuthService authService,
                          @Value("${app.registration.enabled:true}") boolean registrationEnabled) {
        this.authService = authService;
        this.registrationEnabled = registrationEnabled;
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@Valid @RequestBody Credentials request,
                                      Authentication authentication) {
        if (!registrationEnabled && request.role() == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new ApiErrorResponse("REGISTRATION_DISABLED", "self-registration is disabled", identity.security.CorrelationIds.current()));
        }

        if (request.role() != null) {
            if (!isManager(authentication)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(new ApiErrorResponse("FORBIDDEN", "manager role required to provision users", identity.security.CorrelationIds.current()));
            }
            UserSummary created = authService.createUser(request.username(), request.password(), request.role());
            return ResponseEntity.created(URI.create("/api/v1/users/" + created.id())).body(created);
        }

        TokenPair pair = authService.register(request.username(), request.password());
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(pair));
    }

    @PostMapping("/login")
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody Credentials request) {
        return ResponseEntity.ok(toResponse(authService.login(request.username(), request.password())));
    }

    @PostMapping("/refresh")
    public ResponseEntity<TokenResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return ResponseEntity.ok(toResponse(authService.refresh(request.refreshToken())));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshRequest request) {
        authService.logout(request.refreshToken());
        return ResponseEntity.noContent().build();
    }

    private static boolean isManager(Authentication authentication) {
        return authentication != null && authentication.isAuthenticated()
                && authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_MANAGER"::equals);
    }

    private static TokenResponse toResponse(TokenPair pair) {
        return new TokenResponse(pair.accessToken(), pair.refreshToken(), "Bearer", AuthService.ACCESS_TOKEN_SECONDS);
    }

    public record Credentials(
            @NotBlank @Size(min = 3, max = 32) @Pattern(regexp = "[A-Za-z0-9._-]+") String username,
            @NotBlank @Size(min = 8, max = 256) String password,
            @Pattern(regexp = "(?i)REQUESTER|MANAGER") String role) { }

    public record RefreshRequest(@NotBlank @Size(max = 4096) String refreshToken) { }
    public record TokenResponse(String accessToken, String refreshToken, String tokenType, long expiresIn) { }
}
