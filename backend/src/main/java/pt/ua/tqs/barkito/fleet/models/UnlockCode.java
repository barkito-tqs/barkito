package pt.ua.tqs.barkito.fleet.models;

import java.util.random.RandomGenerator;
import java.util.regex.Pattern;

/**
 * US-12: the code printed below a boat's QR code, which the QR code also holds. An end user scans
 * or types it to unlock the boat. It is six digits, may start with 0, and is not the boat code.
 */
public final class UnlockCode {

  /** The number of digits of an unlock code. */
  public static final int LENGTH = 6;

  /**
   * The regular expression of an unlock code, a compile-time constant so that request validation
   * can use it in an annotation. The migration that adds {@code boat.unlock_code} checks the same
   * six digits.
   */
  public static final String PATTERN = "\\d{" + LENGTH + "}";

  private static final int BOUND = (int) Math.pow(10, LENGTH);

  private static final Pattern DIGITS = Pattern.compile(PATTERN);

  private UnlockCode() {}

  /** A random code of {@link #LENGTH} digits. */
  public static String random(RandomGenerator random) {
    return String.format("%0" + LENGTH + "d", random.nextInt(BOUND));
  }

  /** Whether the text is exactly {@link #LENGTH} digits. */
  public static boolean isValid(String code) {
    return code != null && DIGITS.matcher(code).matches();
  }
}
