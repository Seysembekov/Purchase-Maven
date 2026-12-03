package purchase.handler;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import purchase.auth.AuthService;
import purchase.security.CorrelationIds;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @Operation(summary = "Register a REQUESTER account")
    @ApiResponse(responseCode = "201", description = "User created")
    @ApiResponse(responseCode = "409", description = "Username already exists")
    public ResponseEntity<?> register(@Valid @RequestBody Credentials request,
                                      HttpServletRequest servletRequest,
                                      HttpServletResponse servletResponse) {
        try {
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(toResponse(authService.register(request.username(), request.password())));
        } catch (AuthService.UsernameAlreadyExistsException | DataIntegrityViolationException ex) {
            return error(HttpStatus.CONFLICT, "USERNAME_EXISTS", "username already exists",
                    servletRequest, servletResponse);
        }
    }

    @PostMapping("/login")
    @Operation(summary = "Sign in and receive access and refresh tokens")
    @ApiResponse(responseCode = "200", description = "Tokens issued")
    @ApiResponse(responseCode = "401", description = "Invalid credentials")
    public ResponseEntity<?> login(@Valid @RequestBody Credentials request, HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
        try {
            return ResponseEntity.ok(toResponse(
                    authService.login(request.username(), request.password())));
        } catch (AuthenticationException ex) {
            return error(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED",
                    "invalid username or password", servletRequest, servletResponse);
        }
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate refresh token and receive a new token pair")
    public ResponseEntity<?> refresh(@Valid @RequestBody RefreshRequest request, HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
        try {
            return ResponseEntity.ok(toResponse(authService.refresh(request.refreshToken())));
        } catch (AuthenticationException ex) {
            return error(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED",
                    "invalid or expired refresh token", servletRequest, servletResponse);
        }
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke refresh token")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshRequest request) {
        authService.logout(request.refreshToken());
        return ResponseEntity.noContent().build();
    }

    private static TokenResponse toResponse(AuthService.TokenPair pair) {
        return new TokenResponse(pair.accessToken(), pair.refreshToken(),
                "Bearer", AuthService.ACCESS_TOKEN_SECONDS);
    }

    private static ResponseEntity<ApiErrorResponse> error(HttpStatus status, String code, String message,HttpServletRequest request,HttpServletResponse response) {
        String id = CorrelationIds.current();
        CorrelationIds.echo(response, id);
        return ResponseEntity.status(status).body(new ApiErrorResponse(code, message, id));
    }

    public record Credentials(
            @NotBlank @Size(min = 3, max = 32)
            @Pattern(regexp = "[A-Za-z0-9._-]+") String username,
            @NotBlank @Size(min = 8, max = 72) String password
    ) { }

    public record RefreshRequest(@NotBlank String refreshToken) { }

    public record TokenResponse(String accessToken, String refreshToken, String tokenType, long expiresIn) { }
}
