package pt.ua.tqs.barkito.xray;

import app.getxray.xray.junit.customjunitxml.DefaultXrayTestMetadataReader;
import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import org.junit.platform.launcher.TestIdentifier;

/**
 * Reads the Xray metadata of each test for the JUnit XML report (xray-junit-extensions).
 *
 * <ul>
 *   <li>The story a test covers comes from {@code @Requirement} on the method or, failing that, on
 *       its class, so a class that covers one story is annotated once.
 *   <li>The test name is the one Surefire reports ({@code method}, or {@code method(String)[1]} for
 *       each run of a parameterized test), so Xray keeps matching the Tests it already has.
 * </ul>
 */
public class StoryMetadataReader extends DefaultXrayTestMetadataReader {

  private static final String NO_PARAMETERS = "()";

  @Override
  public String getName(TestIdentifier testIdentifier) {
    String name = testIdentifier.getLegacyReportingName();
    return name.endsWith(NO_PARAMETERS)
        ? name.substring(0, name.length() - NO_PARAMETERS.length())
        : name;
  }

  @Override
  public List<String> getRequirements(TestIdentifier testIdentifier) {
    List<String> onMethod = super.getRequirements(testIdentifier);
    if (!onMethod.isEmpty()) {
      return onMethod;
    }
    return getTestClassAnnotation(testIdentifier, Requirement.class)
        .map(requirement -> List.of(requirement.value()))
        .orElse(List.of());
  }
}
