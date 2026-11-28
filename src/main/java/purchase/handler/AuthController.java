package purchase.handler;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.*;
import purchase.auth.AuthService;
import purchase.auth.TokenService;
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
    public ResponseEntity<?> register(@Valid @RequestBody LoginRequest request) {
        try {
            return ResponseEntity.status(HttpStatus.CREATED).body(response(
                    authService.register(request.username(), request.password())));
        } catch (AuthService.UsernameAlreadyExistsException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(
                    new ApiErrorResponse("USERNAME_EXISTS", "username already exists", null));
        }
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate user and issue access and refresh tokens")
    @ApiResponse(responseCode = "200", description = "Tokens issued")
    @ApiResponse(responseCode = "401", description = "Invalid credentials")
    public ResponseEntity<?> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse
    ) {
        try {
            return ResponseEntity.ok(response(authService.login(
                    request.username(), request.password())));
        } catch (AuthenticationException ex) {
            return unauthorized(servletRequest, servletResponse);
        }
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate refresh token")
    public ResponseEntity<?> refresh(
            @Valid @RequestBody RefreshTokenRequest request,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse
    ) {
        try {
            return ResponseEntity.ok(response(authService.refresh(request.refreshToken())));
        } catch (AuthenticationException ex) {
            return unauthorized(servletRequest, servletResponse);
        }
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke refresh token")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshTokenRequest request) {
        authService.logout(request.refreshToken());
        return ResponseEntity.noContent().build();
    }

    private static LoginResponse response(AuthService.TokenPair pair) {
        return new LoginResponse(pair.accessToken(), pair.refreshToken(),
                "Bearer", TokenService.TOKEN_LIFETIME_SECONDS);
    }

    private static ResponseEntity<ApiErrorResponse> unauthorized(
            HttpServletRequest request, HttpServletResponse response
    ) {
        String correlationId = CorrelationIds.get(request);
        CorrelationIds.echo(response, correlationId);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                new ApiErrorResponse("UNAUTHENTICATED", "invalid username, password or refresh token", correlationId));
    }
}
