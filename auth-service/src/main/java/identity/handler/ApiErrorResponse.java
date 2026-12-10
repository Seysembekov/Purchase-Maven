package identity.handler;

public record ApiErrorResponse(String code, String message, String correlationId) {
}
