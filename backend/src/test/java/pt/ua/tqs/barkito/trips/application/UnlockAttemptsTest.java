package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.bdd.TestClock;

/** US-12: an account that types too many invalid unlock codes waits before trying again. */
@Requirement("BRK-52")
class UnlockAttemptsTest {

  private static final Instant TEN_O_CLOCK = Instant.parse("2026-12-08T10:00:00Z");
  private static final String USER = "user-1";

  private final TestClock clock = new TestClock(ZoneId.of("Europe/Lisbon"));
  private UnlockAttempts attempts;

  @BeforeEach
  void tenOClock() {
    clock.set(TEN_O_CLOCK);
    attempts = new UnlockAttempts(clock);
  }

  private void failures(String user, int times) {
    for (int i = 0; i < times; i++) {
      attempts.recordInvalidCode(user);
    }
  }

  @Test
  void fourInvalidCodesStillLetTheUserTry() {
    failures(USER, UnlockAttempts.MAX_INVALID_CODES - 1);

    assertThatCode(() -> attempts.requireCanTry(USER)).doesNotThrowAnyException();
  }

  @Test
  void fiveInvalidCodesBlockTheUser() {
    failures(USER, UnlockAttempts.MAX_INVALID_CODES);

    assertThatThrownBy(() -> attempts.requireCanTry(USER))
        .isInstanceOf(TooManyUnlockAttemptsException.class)
        .hasMessage("Too many invalid codes. Try again in a few minutes.");
  }

  @Test
  void theUserCanTryAgainOnceTheWindowHasPassed() {
    failures(USER, UnlockAttempts.MAX_INVALID_CODES);

    clock.set(TEN_O_CLOCK.plus(UnlockAttempts.WINDOW));

    assertThatCode(() -> attempts.requireCanTry(USER)).doesNotThrowAnyException();
  }

  @Test
  void onlyTheInvalidCodesOfTheLastTenMinutesCount() {
    failures(USER, 3);
    clock.set(TEN_O_CLOCK.plus(Duration.ofMinutes(9)));
    failures(USER, 2);

    assertThatThrownBy(() -> attempts.requireCanTry(USER))
        .isInstanceOf(TooManyUnlockAttemptsException.class);

    clock.set(TEN_O_CLOCK.plus(UnlockAttempts.WINDOW));

    assertThatCode(() -> attempts.requireCanTry(USER)).doesNotThrowAnyException();
  }

  @Test
  void anInvalidCodeAfterTheOldOnesExpiredStartsAFreshCount() {
    failures(USER, UnlockAttempts.MAX_INVALID_CODES - 1);
    clock.set(TEN_O_CLOCK.plus(UnlockAttempts.WINDOW).plusSeconds(1));

    failures(USER, UnlockAttempts.MAX_INVALID_CODES - 1);

    assertThatCode(() -> attempts.requireCanTry(USER)).doesNotThrowAnyException();
  }

  @Test
  void anotherUserIsNotBlocked() {
    failures(USER, UnlockAttempts.MAX_INVALID_CODES);

    assertThatCode(() -> attempts.requireCanTry("user-2")).doesNotThrowAnyException();
  }
}
