package purchase.handler;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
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

    @PostMapping("/login")
    @Operation(summary = "Authenticate a development user and issue a JWT")
    @ApiResponse(responseCode = "200", description = "JWT issued")
    @ApiResponse(responseCode = "400", description = "Invalid login request")
    @ApiResponse(responseCode = "401", description = "Invalid username or password")
    public ResponseEntity<?> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse
    ) {
        String correlationId = CorrelationIds.get(servletRequest);
        CorrelationIds.echo(servletResponse, correlationId);
        try {
            String token = authService.login(request.username(), request.password());
            return ResponseEntity.ok(new LoginResponse(token, "Bearer", TokenService.TOKEN_LIFETIME_SECONDS));
        } catch (AuthenticationException ex) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ApiErrorResponse("UNAUTHENTICATED", "bad username or password", correlationId));
        }
    }
}
