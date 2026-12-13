package purchase.handler;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import purchase.config.PurchaseService;
import purchase.events.PurchaseEventStream;
import purchase.domain.Purchase;
import purchase.domain.PurchaseId;
import purchase.domain.InvalidPurchaseId;
import purchase.domain.PurchaseStatusChange;
import purchase.domain.status.*;

import java.net.URI;
import java.util.List;

@RestController
@SecurityRequirement(name = "bearerAuth")
@RequestMapping("/api/v1/purchases")
public class PurchaseController {
    private final PurchaseService service;
    private final PurchaseEventStream eventStream;

    public PurchaseController(PurchaseService service, PurchaseEventStream eventStream) {
        this.service = service;
        this.eventStream = eventStream;
    }
    @PostMapping
    @Operation(summary = "Create a purchase request")
    @ApiResponse(responseCode = "201", description = "Purchase created")
    @ApiResponse(responseCode = "409", description = "Duplicate business key")
    public ResponseEntity<PurchaseResponse> create(
            @Valid @RequestBody CreatePurchaseRequest request,
            Authentication authentication) {
        Purchase purchase = new Purchase(
                PurchaseId.newId(), request.businessKey(), request.title(),
                request.quantity(), request.price(), actorId(authentication));
        Purchase created = service.register(purchase);
        URI location = URI.create("/api/v1/purchases/" + created.getId().value());
        return ResponseEntity.created(location).body(toResponse(created));
    }
    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Subscribe to purchase status updates")
    public SseEmitter events(Authentication authentication) {
        return eventStream.subscribe(actorId(authentication), isManager(authentication));
    }

    @GetMapping
    @Operation(summary = "List purchases visible to the authenticated user")
    public ResponseEntity<List<PurchaseResponse>> list(Authentication authentication) {
        List<PurchaseResponse> purchases = service
                .listVisibleTo(actorId(authentication), isManager(authentication))
                .stream()
                .map(this::toResponse)
                .toList();
        return ResponseEntity.ok(purchases);
    }
    @GetMapping("/{id}")
    @Operation(summary = "Get a purchase by UUID")
    @ApiResponse(responseCode = "403", description = "Purchase belongs to another requester")
    @ApiResponse(responseCode = "404", description = "Purchase not found")
    public ResponseEntity<PurchaseResponse> getById(
            @PathVariable String id, Authentication authentication) {
        return ResponseEntity.ok(toResponse(service.getById(
                parseId(id), actorId(authentication), isManager(authentication))));
    }
    @GetMapping("/{id}/history")
    @Operation(summary = "Get the status history of a purchase")
    public ResponseEntity<List<PurchaseHistoryResponse>> getHistory(
            @PathVariable String id, Authentication authentication) {
        List<PurchaseHistoryResponse> history = service.getStatusHistory(
                        parseId(id), actorId(authentication), isManager(authentication))
                .stream()
                .map(PurchaseController::toHistoryResponse)
                .toList();
        return ResponseEntity.ok(history);
    }
    @PostMapping("/{id}/submit")
    @Operation(summary = "Submit an owned purchase for manager approval")
    @ApiResponse(responseCode = "403", description = "Only the owner can submit the purchase")
    public ResponseEntity<PurchaseResponse> submit(
            @PathVariable String id, Authentication authentication) {
        return ResponseEntity.ok(toResponse(service.submit(parseId(id), actorId(authentication))));
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve a submitted purchase after a budget check (MANAGER only)")
    @ApiResponse(responseCode = "422", description = "Purchase total exceeds the configured per-purchase budget limit")
    public ResponseEntity<PurchaseResponse> approve(
            @PathVariable String id, Authentication authentication) {
        return ResponseEntity.ok(toResponse(service.approve(
                parseId(id), actorId(authentication), isManager(authentication))));
    }

    @PostMapping("/{id}/stock-confirmation")
    @Operation(summary = "Confirm stock availability and move APPROVED to ORDERED (MANAGER only)")
    public ResponseEntity<PurchaseResponse> confirmStock(
            @PathVariable String id, Authentication authentication) {
        return ResponseEntity.ok(toResponse(service.confirmStockAvailability(
                parseId(id), actorId(authentication), isManager(authentication))));
    }

    @PostMapping("/{id}/delivery-confirmation")
    @Operation(summary = "Confirm delivery and move ORDERED to COMPLETED (MANAGER only)")
    public ResponseEntity<PurchaseResponse> confirmDelivery(
            @PathVariable String id, Authentication authentication) {
        return ResponseEntity.ok(toResponse(service.confirmDelivery(
                parseId(id), actorId(authentication), isManager(authentication))));
    }

    private String actorId(Authentication authentication) {
        if (authentication == null) {
            throw new IllegalStateException("Authenticated principal is required");}
        if (authentication.getPrincipal() instanceof Jwt jwt) {
            String stableUserId = jwt.getClaimAsString("user_id");
            if (stableUserId != null && !stableUserId.isBlank()) {
                return stableUserId;}

            return jwt.getSubject();
        }
        return authentication.getName();
    }

    private static boolean isManager(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_MANAGER"::equals);
    }

    private PurchaseId parseId(String id) {
        try {
            return new PurchaseId(id);
        } catch (IllegalArgumentException ex) {
            throw new InvalidPurchaseId();
        }
    }

    private PurchaseResponse toResponse(Purchase purchase) {
        return new PurchaseResponse(purchase.getId().value(), purchase.getBusinessKey(), statusToken(purchase.getStatus()), purchase.getProductName(), purchase.getQuantity(), purchase.getPrice(), purchase.getCreatedBy(), purchase.isManagerApproved(), purchase.isStockAvailable(), purchase.isDeliveryConfirmed());
    }

    private String statusToken(PurchaseStatus status) {
        if (status instanceof Draft) return "DRAFT";
        if (status instanceof Submitted) return "SUBMITTED";
        if (status instanceof Approved) return "APPROVED";
        if (status instanceof Ordered) return "ORDERED";
        if (status instanceof Completed) return "COMPLETED";
        throw new IllegalArgumentException("Unknown purchase status");
    }

    private static PurchaseHistoryResponse toHistoryResponse(PurchaseStatusChange change) {
        return new PurchaseHistoryResponse(
                change.previousStatus(), change.newStatus(), change.changedBy(), change.changedAt(),
                change.changeReason(), change.correlationId());
    }
}
