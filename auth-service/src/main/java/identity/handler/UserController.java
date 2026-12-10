package identity.handler;

import identity.auth.AuthService;
import identity.auth.UserSummary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {
    private final AuthService authService;

    public UserController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/{id}")
    public ResponseEntity<UserSummary> getById(@PathVariable String id) {
        try {
            return ResponseEntity.ok(authService.getUser(UUID.fromString(id)));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("id must be a UUID");
        }
    }

    @PostMapping
    public ResponseEntity<UserSummary> create(@Valid @RequestBody CreateUserRequest request) {
        UserSummary created = authService.createUser(request.username(), request.password(), request.role());
        return ResponseEntity.created(URI.create("/api/v1/users/" + created.id())).body(created);
    }

    public record CreateUserRequest(
            @NotBlank @Size(min = 3, max = 32) @Pattern(regexp = "[A-Za-z0-9._-]+") String username,
            @NotBlank @Size(min = 8, max = 256) String password,
            @NotBlank @Pattern(regexp = "(?i)REQUESTER|MANAGER") String role) { }
}
