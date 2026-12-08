package pt.ua.tqs.barkito.accounts.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.accounts.models.EndUserProfile;
import pt.ua.tqs.barkito.accounts.repository.CustomerRepository;

class CustomerServiceTest {

  private static final Instant REGISTERED_AT = Instant.parse("2026-12-05T10:00:00Z");
  private static final EndUserProfile ANA =
      new EndUserProfile("sub-ana", "Ana Silva", "ana@barkito.test", LocalDate.of(1990, 5, 15));

  private CustomerService service;

  @BeforeEach
  void setUp() {
    service =
        new CustomerService(rememberingCustomers(), Clock.fixed(REGISTERED_AT, ZoneOffset.UTC));
  }

  /** A repository that keeps the first account of a subject, as the unique column does. */
  private static CustomerRepository rememberingCustomers() {
    Map<String, Customer> stored = new HashMap<>();
    CustomerRepository repository = mock(CustomerRepository.class);
    when(repository.findByIdpSubject(anyString()))
        .thenAnswer(call -> Optional.ofNullable(stored.get(call.<String>getArgument(0))));
    doAnswer(
            call -> {
              String subject = call.getArgument(1);
              stored.putIfAbsent(
                  subject,
                  Customer.restore(
                      call.<UUID>getArgument(0),
                      subject,
                      call.getArgument(2),
                      call.getArgument(3),
                      call.getArgument(4),
                      call.getArgument(5),
                      null,
                      null,
                      null,
                      0));
              return null;
            })
        .when(repository)
        .registerIfAbsent(
            org.mockito.ArgumentMatchers.any(),
            anyString(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any());
    return repository;
  }

  @Test
  @Requirement("BRK-47")
  void theFirstRequestRegistersTheAccountWithTheProfileOfTheToken() {
    Customer account = service.findOrRegister(ANA);

    assertThat(account.idpSubject()).isEqualTo("sub-ana");
    assertThat(account.name()).isEqualTo("Ana Silva");
    assertThat(account.email()).isEqualTo("ana@barkito.test");
    assertThat(account.birthDate()).isEqualTo(LocalDate.of(1990, 5, 15));
    assertThat(account.createdAt()).isEqualTo(REGISTERED_AT);
  }

  @Test
  @Requirement("BRK-47")
  void laterRequestsReturnTheSameAccountAndDoNotChangeIt() {
    Customer first = service.findOrRegister(ANA);

    Customer again =
        service.findOrRegister(
            new EndUserProfile(
                "sub-ana", "Ana Costa", "other@barkito.test", LocalDate.of(2000, 1, 1)));

    assertThat(again.id()).isEqualTo(first.id());
    assertThat(again.name()).isEqualTo("Ana Silva");
    assertThat(again.email()).isEqualTo("ana@barkito.test");
    assertThat(again.birthDate()).isEqualTo(LocalDate.of(1990, 5, 15));
  }

  @Test
  @Requirement("BRK-47")
  void findReturnsAnAccountThatWasRegistered() {
    Customer registered = service.findOrRegister(ANA);

    assertThat(service.find("sub-ana").id()).isEqualTo(registered.id());
  }

  @Test
  @Requirement("BRK-47")
  void findOfASubjectThatNeverMadeARequestFails() {
    assertThatThrownBy(() -> service.find("sub-nobody")).isInstanceOf(NoSuchElementException.class);
  }

  /** BR3: reserving and unlocking queue on the account, so only one of them gives it a boat. */
  @Test
  void lockingTheAccountLocksItsRow() {
    CustomerRepository repository = mock(CustomerRepository.class);
    when(repository.findLockedByIdpSubject("sub-ana"))
        .thenReturn(Optional.of(mock(Customer.class)));

    new CustomerService(repository, Clock.systemUTC()).lockAccount("sub-ana");

    verify(repository).findLockedByIdpSubject("sub-ana");
  }
}
