
package purchase.handler;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "create a purchase")
public record CreatePurchaseRequest(
        @NotBlank(message = "not be blank")
        @Schema(description = "business key", example = "something", requiredMode = Schema.RequiredMode.REQUIRED)
        String businessKey,

        @NotBlank(message = "not be blank")
        @Size(max = 120)
        @Schema(description = "title", example = "PC", maxLength = 120, requiredMode = Schema.RequiredMode.REQUIRED)
        String title
) {
}
