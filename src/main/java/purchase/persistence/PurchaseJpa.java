
package purchase.persistence;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import purchase.domain.Purchase;
import purchase.domain.PurchaseId;
import purchase.domain.PurchaseNotFound;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PurchaseJpa {

    private final EntityManager entityManager;
    private final PurchaseMapper mapper;

    public PurchaseJpa(
            EntityManager entityManager,
            PurchaseMapper mapper
    ) {
        this.entityManager = entityManager;
        this.mapper = mapper;
    }

    @Transactional
    public void insert(Purchase purchase) {
        entityManager.persist(
                mapper.toEntity(purchase)
        );
    }

    // UPDATE EXISTING PURCHASE
    @Transactional
    public void update(Purchase purchase) {

        if (purchase == null) {
            throw new IllegalArgumentException(
                    "Purchase cannot be null"
            );
        }

        UUID id = UUID.fromString(
                purchase.getId().value()
        );

        PurchaseEntity entity = entityManager.find(
                PurchaseEntity.class,
                id
        );

        if (entity == null) {
            throw new PurchaseNotFound(
                    purchase.getId()
            );
        }

        mapper.updateEntity(purchase, entity);
    }

    @Transactional
    public void flush() {
        entityManager.flush();
    }

    @Transactional(readOnly = true)
    public int count(String businessKey) {

        Long result = entityManager.createQuery(
                        """
                        SELECT COUNT(p)
                        FROM PurchaseEntity p
                        WHERE p.businessKey = :businessKey
                        """,
                        Long.class
                )
                .setParameter("businessKey", businessKey)
                .getSingleResult();

        return result.intValue();
    }

    @Transactional(readOnly = true)
    public Optional<Purchase> find(String businessKey) {

        List<PurchaseEntity> result = entityManager.createQuery(
                        """
                        SELECT p
                        FROM PurchaseEntity p
                        WHERE p.businessKey = :businessKey
                        """,
                        PurchaseEntity.class
                )
                .setParameter("businessKey", businessKey)
                .setMaxResults(1)
                .getResultList();

        return result.stream()
                .findFirst()
                .map(mapper::toDomain);
    }

    @Transactional(readOnly = true)
    public Optional<Purchase> findById(PurchaseId id) {

        PurchaseEntity entity = entityManager.find(
                PurchaseEntity.class,
                UUID.fromString(id.value())
        );

        return Optional.ofNullable(entity)
                .map(mapper::toDomain);
    }
}
