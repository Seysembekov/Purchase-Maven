package purchase.handler;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PessimisticLockException;
import org.slf4j.Logger;
import purchase.domain.DownstreamUnavailable;
import purchase.domain.DownstreamRejected;
import purchase.domain.BudgetExceededException;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import purchase.domain.DuplicatePurchase;
import purchase.domain.InvalidPurchaseId;
import purchase.domain.PurchaseNotFound;
import purchase.security.CorrelationIds;

@RestControllerAdvice
public class PurchaseExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(PurchaseExceptionHandler.class);

    private ResponseEntity<ApiErrorResponse> error(HttpStatus status, String code,
                                                   String message, HttpServletRequest request) {
        String id = CorrelationIds.current();
        return ResponseEntity.status(status)
                .header("X-Correlation-Id", id)
                .body(new ApiErrorResponse(code, message, id));
    }

    @ExceptionHandler(DownstreamUnavailable.class)
    public ResponseEntity<ApiErrorResponse> handleDownstreamUnavailable(
            DownstreamUnavailable ex,
            HttpServletRequest request
    ) {
        String id = CorrelationIds.current();

        log.warn("DOWNSTREAM unavailable; correlationId={}", id);

        return error(
                HttpStatus.SERVICE_UNAVAILABLE,
                "DOWNSTREAM",
                "downstream unavailable",
                request
        );
    }

    @ExceptionHandler(DownstreamRejected.class)
    public ResponseEntity<ApiErrorResponse> handleDownstreamRejected(
            DownstreamRejected ex,
            HttpServletRequest request
    ) {
        String id = CorrelationIds.current();

        log.warn("DOWNSTREAM_REJECTED; correlationId={}", id);

        return error(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "DOWNSTREAM_REJECTED",
                "downstream rejected the request",
                request
        );
    }
    @ExceptionHandler(BudgetExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleBudgetExceeded(
            BudgetExceededException ex,
            HttpServletRequest request
    ) {

        return error(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "BUDGET_EXCEEDED",
                "purchase total exceeds the configured per-purchase budget limit",
                request
        );
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDenied(
            AccessDeniedException ex, HttpServletRequest request) {
        return error(HttpStatus.FORBIDDEN, "FORBIDDEN", "not allowed for this purchase or role", request);
    }

    @ExceptionHandler(InvalidPurchaseId.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidPurchaseId(
            InvalidPurchaseId ex, HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION", "id must be a UUID", request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        String message = ex.getBindingResult().getFieldErrors().stream().findFirst()
                .map(fieldError -> fieldError.getField() + " " + fieldError.getDefaultMessage())
                .orElse("request validation failed");
        return error(HttpStatus.BAD_REQUEST, "VALIDATION", message, request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        String message = "id".equals(ex.getName()) ? "id must be a UUID" : "invalid request parameter";
        return error(HttpStatus.BAD_REQUEST, "VALIDATION", message, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidJson(
            HttpMessageNotReadableException ex, HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION", "body must be JSON", request);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNoResourceFound(
            NoResourceFoundException ex, HttpServletRequest request) {
        return error(HttpStatus.NOT_FOUND, "NOT_FOUND", "resource not found", request);
    }

    @ExceptionHandler(PurchaseNotFound.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(
            PurchaseNotFound ex, HttpServletRequest request) {
        return error(HttpStatus.NOT_FOUND, "NOT_FOUND", "purchase not found", request);
    }

    @ExceptionHandler(DuplicatePurchase.class)
    public ResponseEntity<ApiErrorResponse> handleDuplicate(
            DuplicatePurchase ex, HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "DUPLICATE", "purchase with this business key already exists", request);
    }


    @ExceptionHandler({PessimisticLockingFailureException.class, OptimisticLockingFailureException.class,
            LockTimeoutException.class, PessimisticLockException.class})
    public ResponseEntity<ApiErrorResponse> handleConcurrentModification(
            RuntimeException ex, HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "CONCURRENT_MODIFICATION",
                "the purchase was modified concurrently; reload and retry", request);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidTransition(
            IllegalStateException ex, HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "INVALID_TRANSITION",
                "purchase status transition is not allowed", request);
    }

    @ExceptionHandler(DataAccessResourceFailureException.class)
    public ResponseEntity<ApiErrorResponse> handleDatabaseUnavailable(
            DataAccessResourceFailureException ex, HttpServletRequest request) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "DATABASE_UNAVAILABLE",
                "purchase database is temporarily unavailable", request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataIntegrity(
            DataIntegrityViolationException ex, HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "DATA_CONFLICT", "purchase data conflicts with database constraints", request);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiErrorResponse> handleUnsupportedMediaType(
            HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {
        return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED", "unsupported content type", request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> handleBadRequest(
            IllegalArgumentException ex, HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION", "invalid request", request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(
            Exception ex, HttpServletRequest request) {
        String id = CorrelationIds.current();
        log.error("Unexpected Purchase Service error; correlationId={}", id, ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .header("X-Correlation-Id", id)
                .body(new ApiErrorResponse("INTERNAL", "unexpected error", id));
    }
}
