package pt.ua.tqs.barkito.fleet.models;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** US-12: the code printed below a boat's QR code is six digits. */
@Requirement("BRK-52")
class UnlockCodeTest {

  @Test
  void aRandomCodeIsSixDigits() {
    String code = UnlockCode.random(new Random(42));

    assertThat(code).hasSize(UnlockCode.LENGTH).containsOnlyDigits();
  }

  @Test
  void aCodeMayStartWithZero() {
    assertThat(UnlockCode.isValid("012345")).isTrue();
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"722-692", "72269", "7226921", "abcdef", "", " 722692"})
  void anythingButSixDigitsIsNotACode(String code) {
    assertThat(UnlockCode.isValid(code)).isFalse();
  }
}
