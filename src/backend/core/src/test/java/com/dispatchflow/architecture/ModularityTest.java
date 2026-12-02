package com.dispatchflow.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DispatchFlowApplication;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.ApplicationModule;
import org.springframework.modulith.NamedInterface;
import org.springframework.modulith.core.ApplicationModules;

/**
 * Spring Modulith's view of the core (ADR-040, ADR-166). {@code verify()} refuses a cycle between
 * modules and any use of another module's internals, from an adapter as much as from the
 * application layer, which ArchUnit's rules alone let through. The other tests keep each module's
 * declared {@code allowedDependencies} and each published package's {@code @NamedInterface} in
 * step with {@link ApplicationRules}' graph, the one place the graph is written.
 *
 * <p>It sits beside {@link ApplicationRules}, whose package-private graph it reads.
 */
class ModularityTest {

    private static final String ROOT = ProductionClasses.ROOT;
    private static final String KERNEL = "shared";
    private static final String WEB = "web";
    private static final String REPORTING = "reporting";
    private static final String PACKAGE_INFO = ".package-info";

    private static final String API_PACKAGE = "application.api";
    private static final String SPI_PACKAGE = "application.spi";
    private static final String EVENTS_PACKAGE = "events";

    private static final String API = "api";
    private static final String SPI = "spi";
    private static final String EVENTS = "events";

    /** A module's contract packages and the name each one's interface takes (ADR-040). */
    private static final Map<String, String> CONTRACT =
            Map.of(API_PACKAGE, API, SPI_PACKAGE, SPI, EVENTS_PACKAGE, EVENTS);

    /**
     * The kernel's packages a module or {@code web} touches, each its own named interface named
     * after its path below the kernel (ADR-140 decision 1, ADR-166 decision 5).
     */
    private static final Set<String> KERNEL_INTERFACES = Set.of(
            "application",
            "adapter.in.web",
            "adapter.in.web.api",
            "adapter.in.web.model",
            "adapter.out.persistence",
            "adapter.out.sse",
            "adapter.out.clock",
            "adapter.out.optimizer");

    /**
     * What every module and {@code web} may use of the kernel: its base package, which no named
     * interface takes, and every named interface it publishes.
     */
    private static final Set<String> THE_KERNEL = Set.of(KERNEL, interfaceOf(KERNEL, "*"));

    private static String interfaceOf(String module, String name) {
        return module + " :: " + name;
    }

    private static boolean hasContract(String module, String contractPackage) {
        return ProductionClasses.ALL.containPackage(ROOT + "." + module + "." + contractPackage);
    }

    private static Stream<String> contractIfPresent(String module, String contractPackage) {
        return hasContract(module, contractPackage)
                ? Stream.of(interfaceOf(module, CONTRACT.get(contractPackage)))
                : Stream.empty();
    }

    /** Whether a module implements one of another's spi interfaces, along a dashed arrow. */
    private static boolean implementsAnSpiOf(String module, String owner) {
        return ApplicationRules.SPI_IMPLEMENTERS.entrySet().stream()
                .anyMatch(arrow -> arrow.getKey().startsWith(owner + "." + SPI_PACKAGE + ".")
                        && arrow.getValue().equals(module));
    }

    private static Stream<String> apiAndEventsOf(String module) {
        return Stream.concat(contractIfPresent(module, API_PACKAGE), contractIfPresent(module, EVENTS_PACKAGE));
    }

    /**
     * What a module may use of one module its arrows give it: that module's {@code api} and {@code
     * events}, and its {@code spi} along a dashed arrow. Reporting hears its sources only through
     * their {@code events}, and uses the others only by their {@code api} ({@code ApplicationRules}
     * rule 8).
     */
    private static Stream<String> allowedOf(String module, String target) {
        if (module.equals(REPORTING)) {
            return ApplicationRules.REPORTING_SOURCES.contains(target)
                    ? contractIfPresent(target, EVENTS_PACKAGE)
                    : contractIfPresent(target, API_PACKAGE);
        }
        Stream<String> spi =
                implementsAnSpiOf(module, target) ? contractIfPresent(target, SPI_PACKAGE) : Stream.empty();
        return Stream.concat(apiAndEventsOf(target), spi);
    }

    private static Set<String> expectedOf(String module) {
        return Stream.concat(
                        THE_KERNEL.stream(),
                        ApplicationRules.MODULE_GRAPH.get(module).stream().flatMap(target -> allowedOf(module, target)))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /** {@code web}'s list: every module's {@code api} and {@code events}, and the kernel (rule 13). */
    private static Set<String> expectedOfTheWeb() {
        return Stream.concat(
                        THE_KERNEL.stream(),
                        ApplicationRules.MODULE_GRAPH.keySet().stream().flatMap(ModularityTest::apiAndEventsOf))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static Class<?> packageInfoOf(String packageBelowTheRoot) throws ClassNotFoundException {
        return Class.forName(ROOT + "." + packageBelowTheRoot + PACKAGE_INFO);
    }

    private static Set<String> declaredOf(String module) throws ClassNotFoundException {
        ApplicationModule annotation = packageInfoOf(module).getAnnotation(ApplicationModule.class);
        assertThat(annotation)
                .as("%s's package-info carries @ApplicationModule", module)
                .isNotNull();
        return new TreeSet<>(Set.of(annotation.allowedDependencies()));
    }

    private static @Nullable String namedInterfaceOf(String packageBelowTheRoot) throws ClassNotFoundException {
        NamedInterface named = packageInfoOf(packageBelowTheRoot).getAnnotation(NamedInterface.class);
        return named == null ? null : String.join(",", named.value());
    }

    @Test
    void GivenTheCore_WhenItsModulesAreVerified_ThenNoCycleAndOnlyExposedTypesAreUsed() {
        ApplicationModules.of(DispatchFlowApplication.class).verify();
    }

    @Test
    void GivenTheModuleGraph_WhenComparedWithEachModulesAllowedDependencies_ThenTheyAgree()
            throws ClassNotFoundException {
        Map<String, Set<String>> declared = new TreeMap<>();
        Map<String, Set<String>> expected = new TreeMap<>();
        for (String module : ApplicationRules.MODULE_GRAPH.keySet()) {
            declared.put(module, declaredOf(module));
            expected.put(module, expectedOf(module));
        }
        declared.put(WEB, declaredOf(WEB));
        expected.put(WEB, expectedOfTheWeb());
        declared.put(KERNEL, declaredOf(KERNEL));
        expected.put(KERNEL, Set.of());

        assertThat(declared).isEqualTo(expected);
    }

    @Test
    void GivenEachPublishedPackage_WhenItsPackageInfoIsRead_ThenItCarriesTheNamedInterfaceTheListsName()
            throws ClassNotFoundException {
        Map<String, @Nullable String> declared = new TreeMap<>();
        Map<String, String> expected = new TreeMap<>();
        for (String module : ApplicationRules.MODULE_GRAPH.keySet()) {
            for (Map.Entry<String, String> contract : CONTRACT.entrySet()) {
                if (hasContract(module, contract.getKey())) {
                    String packageBelowTheRoot = module + "." + contract.getKey();
                    declared.put(packageBelowTheRoot, namedInterfaceOf(packageBelowTheRoot));
                    expected.put(packageBelowTheRoot, contract.getValue());
                }
            }
        }
        for (String kernelInterface : KERNEL_INTERFACES) {
            String packageBelowTheRoot = KERNEL + "." + kernelInterface;
            declared.put(packageBelowTheRoot, namedInterfaceOf(packageBelowTheRoot));
            expected.put(packageBelowTheRoot, kernelInterface);
        }

        assertThat(declared).isEqualTo(expected);
        assertThat(namedInterfaceOf(KERNEL))
                .as("the kernel's root stays its unnamed interface")
                .isNull();
    }
}
