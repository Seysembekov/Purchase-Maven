package purchase.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Repository
public class AuthJpa {
    private final EntityManager entityManager;

    public AuthJpa(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    public Optional<UserEntity> findUser(String username) {
        return entityManager.createQuery(
                        "select u from UserEntity u where u.username = :username", UserEntity.class)
                .setParameter("username", username)
                .getResultStream()
                .findFirst();
    }

    @Transactional(readOnly = true)
    public boolean usernameExists(String username) {
        return !entityManager.createQuery(
                        "select u.id from UserEntity u where u.username = :username", java.util.UUID.class)
                .setParameter("username", username)
                .setMaxResults(1)
                .getResultList()
                .isEmpty();
    }

    @Transactional
    public UserEntity saveUser(UserEntity user) {
        entityManager.persist(user);
        return user;
    }

    @Transactional
    public void saveRefreshToken(RefreshTokenEntity token) {
        entityManager.persist(token);
    }

    @Transactional
    public Optional<RefreshTokenEntity> findRefreshTokenForUpdate(String tokenHash) {
        return entityManager.createQuery(
                        "select t from RefreshTokenEntity t where t.tokenHash = :tokenHash",
                        RefreshTokenEntity.class)
                .setParameter("tokenHash", tokenHash)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultStream()
                .findFirst();
    }
}
