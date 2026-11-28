package purchase.handler;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "must not be blank")
        @Size(min = 3, max = 32)
        @Pattern(regexp = "[A-Za-z0-9._-]+")
        String username,

        @NotBlank(message = "must not be blank")
        @Size(min = 8, max = 72)
        String password
) {
}
