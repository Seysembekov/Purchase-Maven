package identity.handler;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@SecurityRequirement(name = "bearerAuth")
public class MeController {
    @GetMapping("/api/me")
    @Operation(summary = "Return the authenticated username and authorities")
    public MeResponse me(Authentication authentication) {
        return new MeResponse(authentication.getName(), authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .sorted()
                .toList());
    }

    public record MeResponse(String username, List<String> authorities) { }
}
