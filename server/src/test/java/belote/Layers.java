package belote;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import java.util.List;
import java.util.Set;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Hexagonal layering rules (architecture "Design Paradigm"), built from a root package so they can be checked on
 * the real code ({@code belote}) and on deliberately broken fixtures ({@code layering.fixture}).
 *
 * <p>Layers: the root package itself is the composition root, then {@code adapters}, {@code app} and
 * {@code domain}. Dependencies point inwards only.
 */
final class Layers {

    private final String root;

    private Layers(String root) {
        this.root = root;
    }

    static Layers of(String root) {
        return new Layers(root);
    }

    List<ArchRule> all() {
        return List.of(everyClassIsInALayer(), inwardDependencies(), domainIsPure(), appIsFrameworkFree());
    }

    /** No class lives outside the four layers. */
    ArchRule everyClassIsInALayer() {
        return classes().that().resideInAPackage(root + "..")
                .should().resideInAnyPackage(root, adapters(), app(), domain())
                .allowEmptyShould(true);
    }

    /** adapters -> app -> domain, and nothing depends on the composition root. */
    ArchRule inwardDependencies() {
        return layeredArchitecture().consideringOnlyDependenciesInLayers()
                .withOptionalLayers(true)
                .layer("Root").definedBy(root)
                .layer("Adapters").definedBy(adapters())
                .layer("App").definedBy(app())
                .layer("Domain").definedBy(domain())
                .whereLayer("Root").mayNotBeAccessedByAnyLayer()
                .whereLayer("Adapters").mayOnlyBeAccessedByLayers("Root")
                .whereLayer("App").mayOnlyBeAccessedByLayers("Adapters", "Root")
                .whereLayer("Domain").mayOnlyBeAccessedByLayers("App", "Adapters", "Root");
    }

    /** java.lang classes the domain must not touch: threads and processes. Their nested classes are excluded too. */
    private static final Set<String> FORBIDDEN_JAVA_LANG = Set.of("java.lang.Thread", "java.lang.ThreadLocal",
            "java.lang.Runtime", "java.lang.Process", "java.lang.ProcessBuilder");

    /** java.util subpackages the domain may use. java.util itself is allowed too. */
    private static final Set<String> ALLOWED_JAVA_UTIL = Set.of("java.util.function", "java.util.stream",
            "java.util.random");

    /**
     * The domain depends only on java.lang (without threads, processes and java.lang.reflect; java.lang.runtime
     * and java.lang.invoke are needed by records and pattern switches), java.util with function, stream and random,
     * java.math, and itself.
     */
    ArchRule domainIsPure() {
        String domainPackage = root + ".domain";
        DescribedPredicate<JavaClass> allowed = new DescribedPredicate<>(
                "reside in java.lang (no threads, processes or reflection), java.util (with function, stream, "
                        + "random), java.math or " + domainPackage) {
            @Override
            public boolean test(JavaClass target) {
                JavaClass base = target.getBaseComponentType();
                if (base.isPrimitive()) {
                    return true;
                }
                String pkg = base.getPackageName();
                String outer = base.getName().split("\\$", 2)[0];
                return (pkg.equals("java.lang") && !FORBIDDEN_JAVA_LANG.contains(outer))
                        || within(pkg, "java.lang.runtime") || within(pkg, "java.lang.invoke")
                        || pkg.equals("java.util") || ALLOWED_JAVA_UTIL.contains(pkg)
                        || within(pkg, "java.math")
                        || within(pkg, domainPackage);
            }
        };
        return classes().that().resideInAPackage(domain())
                .should().onlyDependOnClassesThat(allowed)
                .allowEmptyShould(true);
    }

    /** The application layer uses no Spring, Jackson, WebSocket or JDBC, and no logging API but SLF4J. */
    ArchRule appIsFrameworkFree() {
        return noClasses().that().resideInAPackage(app())
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework..",
                        "tools.jackson..", "com.fasterxml.jackson..",
                        "jakarta.websocket..", "javax.websocket..",
                        "java.sql..", "javax.sql..",
                        "ch.qos.logback..", "org.apache.logging..", "org.apache.commons.logging..",
                        "java.util.logging..", "org.jboss.logging..")
                .allowEmptyShould(true);
    }

    private String adapters() {
        return root + ".adapters..";
    }

    private String app() {
        return root + ".app..";
    }

    private String domain() {
        return root + ".domain..";
    }

    private static boolean within(String pkg, String parent) {
        return pkg.equals(parent) || pkg.startsWith(parent + ".");
    }
}
