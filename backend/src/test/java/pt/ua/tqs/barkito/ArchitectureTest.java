package pt.ua.tqs.barkito;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Optional;

/**
 * Boundaries of the modular monolith (Product Specification 4.3, docs/ARCHITECTURE.md). Each module
 * is a package {@code pt.ua.tqs.barkito.<module>} with {@code controller}, {@code application},
 * {@code models} and {@code repository} subpackages, plus {@code port} and {@code adapter} when it
 * has an external integration.
 */
@AnalyzeClasses(
    packages = "pt.ua.tqs.barkito",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  private static final String ROOT_PACKAGE = "pt.ua.tqs.barkito.";
  private static final String CROSS_CUTTING_CONFIG = "config";

  /** The model holds the business rules and stays free of Spring and of the other layers. */
  @ArchTest
  static final ArchRule modelsDependOnNothingOutsideThemselves =
      noClasses()
          .that()
          .resideInAPackage("..models..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "..application..",
              "..controller..",
              "..repository..",
              "..port..",
              "..adapter..",
              "org.springframework..");

  @ArchTest
  static final ArchRule repositoriesDependOnlyOnModels =
      noClasses()
          .that()
          .resideInAPackage("..repository..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..application..", "..controller..", "..port..", "..adapter..");

  @ArchTest
  static final ArchRule applicationDoesNotDependOnControllersOrAdapters =
      noClasses()
          .that()
          .resideInAPackage("..application..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..controller..", "..adapter..");

  @ArchTest
  static final ArchRule controllersDoNotUseRepositories =
      noClasses()
          .that()
          .resideInAPackage("..controller..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("..repository..");

  /** A module reaches another module through its services or models, never its repositories. */
  @ArchTest
  static final ArchRule repositoriesAreUsedOnlyByTheirOwnModule =
      classes()
          .that()
          .resideInAPackage("pt.ua.tqs.barkito..")
          .should(onlyUseRepositoriesOfTheirOwnModule());

  /** No module reaches into another module's adapters. */
  @ArchTest
  static final ArchRule adaptersOfDifferentModulesAreIndependent =
      slices().matching("pt.ua.tqs.barkito.(*).adapter..").should().notDependOnEachOther();

  @ArchTest
  static final ArchRule modulesAreFreeOfCycles =
      slices().matching("pt.ua.tqs.barkito.(*)..").should().beFreeOfCycles();

  private static ArchCondition<JavaClass> onlyUseRepositoriesOfTheirOwnModule() {
    return new ArchCondition<>("only use the repositories of their own module") {
      @Override
      public void check(JavaClass origin, ConditionEvents events) {
        Optional<String> originModule = moduleOf(origin);
        if (originModule.isEmpty() || originModule.get().equals(CROSS_CUTTING_CONFIG)) {
          return;
        }
        for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
          JavaClass target = dependency.getTargetClass();
          boolean isRepository = target.getPackageName().contains(".repository");
          Optional<String> targetModule = moduleOf(target);
          if (isRepository
              && targetModule.isPresent()
              && !targetModule.get().equals(originModule.get())) {
            events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
          }
        }
      }
    };
  }

  private static Optional<String> moduleOf(JavaClass javaClass) {
    String packageName = javaClass.getPackageName();
    if (!packageName.startsWith(ROOT_PACKAGE)) {
      return Optional.empty();
    }
    String rest = packageName.substring(ROOT_PACKAGE.length());
    int dot = rest.indexOf('.');
    return Optional.of(dot < 0 ? rest : rest.substring(0, dot));
  }
}
