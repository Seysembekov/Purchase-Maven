package purchase.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "purchase_status_history")
public class PurchaseStatusHistoryEntity {

    @Id
    @Column(name = "id", nullable = false, columnDefinition = "uuid")
    private UUID id;

    @Column(name = "purchase_id", nullable = false, columnDefinition = "uuid")
    private UUID purchaseId;

    @Column(name = "sequence_no", nullable = false, insertable = false, updatable = false)
    private Long sequenceNo;

    @Column(name = "previous_status", length = 20)
    private String previousStatus;

    @Column(name = "new_status", nullable = false, length = 20)
    private String newStatus;

    @Column(name = "changed_by", nullable = false, length = 100)
    private String changedBy;

    @Column(name = "change_reason", nullable = false, length = 500)
    private String changeReason;

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @Column(name = "changed_at", nullable = false)
    private OffsetDateTime changedAt;

    protected PurchaseStatusHistoryEntity() {
    }

    public PurchaseStatusHistoryEntity(UUID purchaseId, String previousStatus, String newStatus,
                                       String changedBy, String changeReason, String correlationId) {
        this.id = UUID.randomUUID();
        this.purchaseId = purchaseId;
        this.previousStatus = previousStatus;
        this.newStatus = newStatus;
        this.changedBy = changedBy;
        this.changeReason = changeReason;
        this.correlationId = correlationId;
        this.changedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getSequenceNo() { return sequenceNo; }
    public String getPreviousStatus() { return previousStatus; }
    public String getNewStatus() { return newStatus; }
    public String getChangedBy() { return changedBy; }
    public String getChangeReason() { return changeReason; }
    public String getCorrelationId() { return correlationId; }
    public OffsetDateTime getChangedAt() { return changedAt; }
}
