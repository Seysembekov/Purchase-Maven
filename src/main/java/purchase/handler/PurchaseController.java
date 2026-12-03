package purchase.handler;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import purchase.config.PurchaseService;
import purchase.domain.Purchase;
import purchase.domain.PurchaseId;
import purchase.domain.InvalidPurchaseId;
import purchase.domain.status.*;

import java.math.BigDecimal;
import java.net.URI;

@RestController
@SecurityRequirement(name = "bearerAuth")
@RequestMapping("/api/v1/purchases")
public class PurchaseController {
    private final PurchaseService service;

    public PurchaseController(PurchaseService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Create a purchase")
    @ApiResponse(responseCode = "201", description = "Purchase created")
    @ApiResponse(responseCode = "400", description = "Validation error")
    @ApiResponse(responseCode = "409", description = "Duplicate business key")
    public ResponseEntity<PurchaseResponse> create(@Valid @RequestBody CreatePurchaseRequest request) {
        Purchase purchase = new Purchase(PurchaseId.newId(), request.businessKey(), request.title(), 1, BigDecimal.ZERO);
        service.register(purchase);
        URI location = URI.create("/api/v1/purchases/" + purchase.getId().value());
        return ResponseEntity.created(location).body(toResponse(purchase));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a purchase by UUID")
    @ApiResponse(responseCode = "200", description = "Purchase found")
    @ApiResponse(responseCode = "400", description = "Invalid UUID")
    @ApiResponse(responseCode = "404", description = "Purchase not found")
    public ResponseEntity<PurchaseResponse> getById(@PathVariable String id) {
        return ResponseEntity.ok(toResponse(service.getById(parseId(id))));
    }

    @PostMapping("/{id}/submit")
    @Operation(summary = "Submit a purchase for manager approval")
    @ApiResponse(responseCode = "200", description = "Purchase submitted")
    @ApiResponse(responseCode = "401", description = "Authentication required")
    public ResponseEntity<PurchaseResponse> submit(@PathVariable String id, Authentication authentication) {
        return ResponseEntity.ok(toResponse(service.submit(parseId(id), authentication.getName())));
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve a submitted purchase (MANAGER only)")
    @ApiResponse(responseCode = "200", description = "Purchase approved")
    @ApiResponse(responseCode = "401", description = "Authentication required")
    @ApiResponse(responseCode = "403", description = "Manager role required")
    @ApiResponse(responseCode = "503", description = "Budget service unavailable")
    @ApiResponse(responseCode = "422", description = "Budget service rejected the request")
    public ResponseEntity<PurchaseResponse> approve(@PathVariable String id, Authentication authentication) {
        return ResponseEntity.ok(toResponse(service.approve(parseId(id), authentication.getName())));
    }

    private PurchaseId parseId(String id) {
        try {
            return new PurchaseId(id);
        } catch (IllegalArgumentException ex) {
            throw new InvalidPurchaseId();
        }
    }

    private PurchaseResponse toResponse(Purchase purchase) {
        return new PurchaseResponse(purchase.getId().value(), purchase.getBusinessKey(),
                statusToken(purchase.getStatus()), purchase.getProductName());
    }

    private String statusToken(PurchaseStatus status) {
        if (status instanceof Draft) return "DRAFT";
        if (status instanceof Submitted) return "SUBMITTED";
        if (status instanceof Approved) return "APPROVED";
        if (status instanceof Ordered) return "ORDERED";
        if (status instanceof Completed) return "COMPLETED";
        throw new IllegalArgumentException("Unknown purchase status");
    }
}
