package purchase.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import purchase.domain.ApprovalInProgress;
import purchase.domain.Purchase;
import purchase.domain.PurchaseId;
import purchase.domain.PurchaseNotFound;
import purchase.domain.PurchaseStatusChange;
import purchase.domain.status.PurchaseStatus;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PurchaseJpa {

    private static final int LOCK_TIMEOUT_MILLIS = 1500;

    private final EntityManager entityManager;
    private final PurchaseMapper mapper;

    public PurchaseJpa(EntityManager entityManager, PurchaseMapper mapper) {
        this.entityManager = entityManager;
        this.mapper = mapper;
    }

    @Transactional
    public void insert(Purchase purchase) {
        entityManager.persist(mapper.toEntity(purchase));
        entityManager.flush();
    }

    @Transactional
    public void update(Purchase purchase) {
        UUID id = UUID.fromString(purchase.getId().value());

        PurchaseEntity entity = findEntityForUpdate(id);

        if (entity == null) {
            throw new PurchaseNotFound(purchase.getId());
        }

        mapper.updateEntity(purchase, entity);
        entityManager.flush();
    }

    @Transactional
    public void recordStatusChange(
            PurchaseId purchaseId,
            PurchaseStatus previous,
            PurchaseStatus current,
            String changedBy,
            String changeReason,
            String correlationId
    ) {
        entityManager.persist(new PurchaseStatusHistoryEntity(
                UUID.fromString(purchaseId.value()),
                previous == null ? null : mapper.toStatusToken(previous),
                mapper.toStatusToken(current),
                changedBy,
                changeReason,
                correlationId
        ));
    }

    @Transactional(readOnly = true)
    public Optional<Purchase> findById(PurchaseId id) {
        PurchaseEntity entity = entityManager.find(
                PurchaseEntity.class,
                UUID.fromString(id.value())
        );

        return Optional.ofNullable(entity).map(mapper::toDomain);
    }

    @Transactional(readOnly = true)
    public List<Purchase> findAllVisibleTo(String actor, boolean manager) {
        String jpql = manager
                ? "select p from PurchaseEntity p order by p.createdAt desc"
                : "select p from PurchaseEntity p where p.createdBy = :actor order by p.createdAt desc";

        TypedQuery<PurchaseEntity> query = entityManager.createQuery(jpql, PurchaseEntity.class);
        if (!manager) {
            query.setParameter("actor", actor);
        }

        return query.getResultList().stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Transactional
    public Optional<Purchase> findByIdForUpdate(PurchaseId id) {
        PurchaseEntity entity = findEntityForUpdate(
                UUID.fromString(id.value())
        );

        return Optional.ofNullable(entity).map(mapper::toDomain);
    }

    @Transactional
    public ApprovalReservation reserveApproval(
            PurchaseId id,
            OffsetDateTime staleBefore
    ) {
        PurchaseEntity entity = findEntityForUpdate(
                UUID.fromString(id.value())
        );

        if (entity == null) {
            throw new PurchaseNotFound(id);
        }

        Purchase purchase = mapper.toDomain(entity);

        if (entity.isManagerApproved()) {
            return ApprovalReservation.alreadyApproved(purchase);
        }

        if (!"SUBMITTED".equals(entity.getStatus())) {
            throw new IllegalStateException(
                    "Only submitted purchases can be approved"
            );
        }

        boolean reservationIsFresh =
                entity.isApprovalInProgress()
                        && entity.getApprovalStartedAt() != null
                        && entity.getApprovalStartedAt().isAfter(staleBefore);

        if (reservationIsFresh) {
            throw new ApprovalInProgress();
        }

        UUID operationId = UUID.randomUUID();

        entity.setApprovalInProgress(true);
        entity.setApprovalOperationId(operationId);
        entity.setApprovalStartedAt(
                OffsetDateTime.now(ZoneOffset.UTC)
        );

        entityManager.flush();

        return new ApprovalReservation(
                purchase,
                operationId,
                false
        );
    }

    @Transactional
    public boolean isApprovalReservationActive(
            PurchaseId id,
            UUID operationId
    ) {
        PurchaseEntity entity = entityManager.find(
                PurchaseEntity.class,
                UUID.fromString(id.value())
        );

        return entity != null
                && entity.isApprovalInProgress()
                && operationId.equals(entity.getApprovalOperationId());
    }

    @Transactional
    public void clearApprovalReservation(
            PurchaseId id,
            UUID operationId
    ) {
        PurchaseEntity entity = entityManager.find(
                PurchaseEntity.class,
                UUID.fromString(id.value())
        );

        if (entity == null
                || !entity.isApprovalInProgress()
                || !operationId.equals(entity.getApprovalOperationId())) {
            return;
        }

        entity.setApprovalInProgress(false);
        entity.setApprovalOperationId(null);
        entity.setApprovalStartedAt(null);

        entityManager.flush();
    }

    @Transactional(readOnly = true)
    public List<PurchaseStatusChange> findStatusHistory(PurchaseId id) {
        return entityManager.createQuery(
                        "select h from PurchaseStatusHistoryEntity h "
                                + "where h.purchaseId = :purchaseId "
                                + "order by h.sequenceNo asc",
                        PurchaseStatusHistoryEntity.class
                )
                .setParameter(
                        "purchaseId",
                        UUID.fromString(id.value())
                )
                .getResultList()
                .stream()
                .map(history -> new PurchaseStatusChange(
                        history.getPreviousStatus(),
                        history.getNewStatus(),
                        history.getChangedBy(),
                        history.getChangedAt(),
                        history.getChangeReason(),
                        history.getCorrelationId()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public int count(String businessKey) {
        Long result = entityManager.createQuery(
                        "select count(p) from PurchaseEntity p "
                                + "where p.businessKey = :businessKey",
                        Long.class
                )
                .setParameter("businessKey", businessKey)
                .getSingleResult();

        return result.intValue();
    }

    private PurchaseEntity findEntityForUpdate(UUID id) {
        return entityManager.find(
                PurchaseEntity.class,
                id,
                LockModeType.PESSIMISTIC_WRITE,
                Map.of(
                        "jakarta.persistence.lock.timeout",
                        LOCK_TIMEOUT_MILLIS
                )
        );
    }
}