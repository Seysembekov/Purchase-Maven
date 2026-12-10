package purchase.domain;

import purchase.domain.status.Draft;
import purchase.domain.status.PurchaseStatus;

import java.math.BigDecimal;

public class Purchase {

    private final PurchaseId id;
    private final String businessKey;
    private final String productName;
    private final int quantity;
    private final BigDecimal price;
    private final String createdBy;

    private PurchaseStatus status;
    private boolean managerApproved;
    private boolean stockAvailable;
    private boolean deliveryConfirmed;

    public Purchase(PurchaseId id, String businessKey, String productName,
                    int quantity, BigDecimal price) {
        this(id, businessKey, productName, quantity, price, "system");
    }

    public Purchase(PurchaseId id, String businessKey, String productName,
                    int quantity, BigDecimal price, String createdBy) {
        if (id == null) {
            throw new IllegalArgumentException("PurchaseId cannot be null");
        }
        if (businessKey == null || businessKey.isBlank()) {
            throw new IllegalArgumentException("Business key cannot be empty");
        }
        if (createdBy == null || createdBy.isBlank()) {
            throw new IllegalArgumentException("Creator subject cannot be empty");
        }

        this.id = id;
        this.businessKey = businessKey.trim();
        this.productName = productName;
        this.quantity = quantity;
        this.price = price;
        this.createdBy = createdBy;
        this.status = new Draft();
    }

    public PurchaseId getId() { return id; }
    public String getBusinessKey() { return businessKey; }
    public String getProductName() { return productName; }
    public int getQuantity() { return quantity; }
    public BigDecimal getPrice() { return price; }
    public String getCreatedBy() { return createdBy; }
    public PurchaseStatus getStatus() { return status; }
    public boolean isManagerApproved() { return managerApproved; }
    public boolean isStockAvailable() { return stockAvailable; }
    public boolean isDeliveryConfirmed() { return deliveryConfirmed; }

    public void changeStatus(PurchaseStatus status) {
        if (status == null) {
            throw new IllegalArgumentException("Status cannot be null");
        }
        this.status = status;
    }

    public void markManagerApproved() { this.managerApproved = true; }
    public void markStockAvailable() { this.stockAvailable = true; }
    public void confirmDelivery() { this.deliveryConfirmed = true; }
}
