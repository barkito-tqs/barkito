package pt.ua.tqs.barkito.accounts.repository;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.ua.tqs.barkito.accounts.models.Customer;

public interface CustomerRepository extends JpaRepository<Customer, UUID> {

  Optional<Customer> findByIdpSubject(String idpSubject);

  /** The account, locked until the transaction ends, so that two changes of it queue. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from Customer c where c.idpSubject = :idpSubject")
  Optional<Customer> findLockedByIdpSubject(@Param("idpSubject") String idpSubject);

  /** The account with this id, locked until the transaction ends. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from Customer c where c.id = :id")
  Optional<Customer> findLockedById(@Param("id") UUID id);

  /**
   * Stores a new account with its profile, no payment method and no debt, unless one already has
   * this subject. Two first requests of the same user at once therefore register one account, and
   * neither fails. The profile of an existing account is never changed.
   */
  @Modifying
  @Query(
      value =
          "insert into customer (id, idp_subject, name, email, birth_date, created_at, debt_cents)"
              + " values (:id, :idpSubject, :name, :email, :birthDate, :createdAt, 0)"
              + " on conflict (idp_subject) do nothing",
      nativeQuery = true)
  void registerIfAbsent(
      @Param("id") UUID id,
      @Param("idpSubject") String idpSubject,
      @Param("name") String name,
      @Param("email") String email,
      @Param("birthDate") LocalDate birthDate,
      @Param("createdAt") Instant createdAt);
}
