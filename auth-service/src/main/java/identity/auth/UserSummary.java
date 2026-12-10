package identity.auth;

import identity.persistence.UserRole;

import java.time.OffsetDateTime;
import java.util.UUID;

public record UserSummary(UUID id, String username, UserRole role, OffsetDateTime createdAt) {
}
