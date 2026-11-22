package belote;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.CompositeArchRule;
import com.tngtech.archunit.lang.EvaluationResult;

/** The layering rules hold on the main classes, and catch the violations planted in {@code layering.fixture}. */
class LayeringTest {

    private static final JavaClasses MAIN = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("belote");

    private static final JavaClasses FIXTURE = new ClassFileImporter().importPackages("layering.fixture");

    private static final Layers FIXTURE_LAYERS = Layers.of("layering.fixture");

    @Test
    void mainClassesAreLayered() {
        assertThat(MAIN.contain(BeloteApplication.class)).isTrue();
        assertThat(MAIN.contain(LayeringTest.class)).isFalse();
        CompositeArchRule.of(Layers.of("belote").all()).check(MAIN);
    }

    @Test
    void domainUsingAppFails() {
        assertThat(violations(FIXTURE_LAYERS.inwardDependencies()))
                .contains("layering.fixture.domain.DomainUsesApp")
                .doesNotContain("layering.fixture.domain.CleanDomain");
    }

    @Test
    void appUsingAnAdapterFails() {
        assertThat(violations(FIXTURE_LAYERS.inwardDependencies()))
                .contains("layering.fixture.app.AppUsesAdapter");
    }

    @Test
    void appUsingSpringOrJacksonFails() {
        assertThat(violations(FIXTURE_LAYERS.appIsFrameworkFree()))
                .contains("layering.fixture.app.AppUsesSpring")
                .contains("layering.fixture.app.AppUsesJackson")
                .doesNotContain("layering.fixture.app.AppService")
                .doesNotContain("layering.fixture.app.AppUsesAdapter");
    }

    @Test
    void domainUsingConcurrencyOrAnotherLayerFails() {
        assertThat(violations(FIXTURE_LAYERS.domainIsPure()))
                .contains("layering.fixture.domain.DomainUsesConcurrent")
                .contains("layering.fixture.domain.DomainUsesApp")
                .contains("layering.fixture.domain.DomainUsesThread")
                .contains("layering.fixture.domain.DomainUsesLogging")
                .doesNotContain("layering.fixture.domain.CleanDomain");
    }

    private static String violations(ArchRule rule) {
        EvaluationResult result = rule.evaluate(FIXTURE);
        assertThat(result.hasViolation()).as("violations of: %s", rule.getDescription()).isTrue();
        return String.join("\n", result.getFailureReport().getDetails());
    }
}
