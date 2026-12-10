package purchase.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "purchase_request")
public class PurchaseEntity {

    @Id
    @Column(name = "id", nullable = false, columnDefinition = "uuid")
    private UUID id;

    @Column(name = "business_key", nullable = false, unique = true, columnDefinition = "text")
    private String businessKey;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "product_name", nullable = false, columnDefinition = "text")
    private String productName;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "price", nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Column(name = "manager_approved", nullable = false)
    private boolean managerApproved;

    @Column(name = "stock_available", nullable = false)
    private boolean stockAvailable;

    @Column(name = "delivery_confirmed", nullable = false)
    private boolean deliveryConfirmed;

    @Column(name = "created_by", nullable = false, length = 100)
    private String createdBy;

    @Column(name = "approval_in_progress", nullable = false)
    private boolean approvalInProgress;

    @Column(name = "approval_operation_id", columnDefinition = "uuid")
    private UUID approvalOperationId;

    @Column(name = "approval_started_at")
    private OffsetDateTime approvalStartedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected PurchaseEntity() {
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getBusinessKey() { return businessKey; }
    public void setBusinessKey(String businessKey) { this.businessKey = businessKey; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public boolean isManagerApproved() { return managerApproved; }
    public void setManagerApproved(boolean managerApproved) { this.managerApproved = managerApproved; }
    public boolean isStockAvailable() { return stockAvailable; }
    public void setStockAvailable(boolean stockAvailable) { this.stockAvailable = stockAvailable; }
    public boolean isDeliveryConfirmed() { return deliveryConfirmed; }
    public void setDeliveryConfirmed(boolean deliveryConfirmed) { this.deliveryConfirmed = deliveryConfirmed; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public boolean isApprovalInProgress() { return approvalInProgress; }
    public void setApprovalInProgress(boolean approvalInProgress) { this.approvalInProgress = approvalInProgress; }
    public UUID getApprovalOperationId() { return approvalOperationId; }
    public void setApprovalOperationId(UUID approvalOperationId) { this.approvalOperationId = approvalOperationId; }
    public OffsetDateTime getApprovalStartedAt() { return approvalStartedAt; }
    public void setApprovalStartedAt(OffsetDateTime approvalStartedAt) { this.approvalStartedAt = approvalStartedAt; }
    public long getVersion() { return version; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
