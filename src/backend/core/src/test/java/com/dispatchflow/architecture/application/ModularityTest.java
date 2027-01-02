package com.dispatchflow.architecture.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DispatchFlowApplication;
import com.dispatchflow.architecture.ProductionClasses;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.NamedInterface;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;

/**
 * Spring Modulith's view of the core (ADR-040, ADR-166). {@code verify()} refuses a cycle between
 * modules and any use of another module's internals. That covers the adapters too, where {@link
 * ApplicationRules} alone would let one use another module's services along an arrow of the graph.
 *
 * <p>The other tests keep the {@code allowedDependencies} of each module and of {@code web} in step
 * with {@link ApplicationRules}' graph and dashed arrows, keep the kernel's empty, and keep each
 * published package's {@code @NamedInterface} in step with the lists here.
 *
 * <p>It sits beside {@link ApplicationRules}, whose package-private graph it reads.
 */
class ModularityTest {

    private static final String ROOT = ProductionClasses.ROOT;
    private static final String KERNEL = "shared";
    private static final String WEB = "web";
    private static final String PACKAGE_INFO = ".package-info";

    private static final String API_PACKAGE = "application.api";
    private static final String SPI_PACKAGE = "application.spi";
    private static final String EVENTS_PACKAGE = "events";

    private static final String API = "api";
    private static final String SPI = "spi";
    private static final String EVENTS = "events";

    /** A module's contract packages, and the name each is published under (ADR-040). */
    private static final Map<String, String> CONTRACT =
            Map.of(API_PACKAGE, API, SPI_PACKAGE, SPI, EVENTS_PACKAGE, EVENTS);

    /**
     * The kernel's packages that it publishes to the modules and {@code web}, each its own named
     * interface named after its path below the kernel (ADR-140 decision 1, ADR-166 decision 5).
     */
    private static final Set<String> KERNEL_INTERFACES = Set.of(
            "application",
            "adapter.in.web",
            "adapter.in.web.api",
            "adapter.in.web.model",
            "adapter.out.persistence",
            "adapter.out.sse",
            "adapter.out.clock",
            "adapter.out.optimizer",
            "adapter.out.optimizer.api",
            "adapter.out.optimizer.model");

    /**
     * What every module and {@code web} may use of the kernel: its base package, which no named
     * interface takes, and every named interface it publishes.
     */
    private static final Set<String> THE_KERNEL = Set.of(KERNEL, interfaceDependency(KERNEL, "*"));

    private static String interfaceDependency(String module, String name) {
        return module + " :: " + name;
    }

    private static boolean hasContract(String module, String contractPackage) {
        return ProductionClasses.ALL.containPackage(ROOT + "." + module + "." + contractPackage);
    }

    private static Stream<String> contractIfPresent(String module, String contractPackage) {
        return hasContract(module, contractPackage)
                ? Stream.of(interfaceDependency(module, CONTRACT.get(contractPackage)))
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
     * What a module may use of a module that one of its arrows points at: that module's {@code api}
     * and {@code events}, and its {@code spi} along a dashed arrow. Reporting gets only the {@code
     * events} of the modules it reports on ({@code ApplicationRules} rule 8), and only the {@code
     * api} of the others.
     */
    private static Stream<String> interfacesAllowedFrom(String module, String target) {
        if (module.equals(ApplicationRules.REPORTING)) {
            return ApplicationRules.REPORTING_SOURCES.contains(target)
                    ? contractIfPresent(target, EVENTS_PACKAGE)
                    : contractIfPresent(target, API_PACKAGE);
        }
        Stream<String> spi =
                implementsAnSpiOf(module, target) ? contractIfPresent(target, SPI_PACKAGE) : Stream.empty();
        return Stream.concat(apiAndEventsOf(target), spi);
    }

    private static Set<String> expectedDependencies(String module) {
        return Stream.concat(
                        THE_KERNEL.stream(),
                        ApplicationRules.MODULE_GRAPH.get(module).stream()
                                .flatMap(target -> interfacesAllowedFrom(module, target)))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /** {@code web}'s list: every module's {@code api} and {@code events}, and the kernel (rule 13). */
    private static Set<String> expectedWebDependencies() {
        return Stream.concat(
                        THE_KERNEL.stream(),
                        ApplicationRules.MODULE_GRAPH.keySet().stream().flatMap(ModularityTest::apiAndEventsOf))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static Class<?> packageInfoOf(String packageBelowTheRoot) throws ClassNotFoundException {
        return Class.forName(ROOT + "." + packageBelowTheRoot + PACKAGE_INFO);
    }

    private static Set<String> declaredDependencies(String module) throws ClassNotFoundException {
        org.springframework.modulith.ApplicationModule annotation =
                packageInfoOf(module).getAnnotation(org.springframework.modulith.ApplicationModule.class);
        assertThat(annotation)
                .as("%s's package-info carries @ApplicationModule", module)
                .isNotNull();
        // An open module would leave Modulith's cycle detection and expose all its internals.
        assertThat(annotation.type())
                .as("%s is a closed module", module)
                .isEqualTo(org.springframework.modulith.ApplicationModule.Type.CLOSED);
        List<String> allowed = List.of(annotation.allowedDependencies());
        assertThat(allowed).as("%s's allowed dependencies", module).doesNotHaveDuplicates();
        return new TreeSet<>(allowed);
    }

    private static @Nullable String namedInterfaceOf(String packageBelowTheRoot) throws ClassNotFoundException {
        NamedInterface named = packageInfoOf(packageBelowTheRoot).getAnnotation(NamedInterface.class);
        return named == null ? null : String.join(",", named.value());
    }

    /** What Spring Modulith must see: the graph's modules, the kernel and {@code web}. */
    private static Set<String> expectedModules() {
        Set<String> modules = new TreeSet<>(ApplicationRules.MODULE_GRAPH.keySet());
        modules.add(KERNEL);
        modules.add(WEB);
        return modules;
    }

    /**
     * Each named interface a module should publish, and the one package it covers: a module's
     * contract packages, the kernel's published packages, and none for {@code web}.
     */
    private static Map<String, String> expectedInterfacesOf(String module) {
        Map<String, String> interfaces = new TreeMap<>();
        if (module.equals(KERNEL)) {
            KERNEL_INTERFACES.forEach(name -> interfaces.put(name, ROOT + "." + KERNEL + "." + name));
        } else if (!module.equals(WEB)) {
            CONTRACT.forEach((contractPackage, name) -> {
                if (hasContract(module, contractPackage)) {
                    interfaces.put(name, ROOT + "." + module + "." + contractPackage);
                }
            });
        }
        return interfaces;
    }

    /** The packages a module's named interface draws its types from, as Modulith reads them. */
    private static Map<String, Set<String>> publishedPackagesOf(ApplicationModule module) {
        Map<String, Set<String>> published = new TreeMap<>();
        module.getNamedInterfaces().stream()
                .filter(named -> named.isNamed())
                .forEach(named -> published.put(
                        named.getName(),
                        named.asJavaClasses()
                                .map(type -> type.getPackageName())
                                .collect(Collectors.toCollection(TreeSet::new))));
        return published;
    }

    @Test
    void GivenTheCore_WhenItsModulesAreVerified_ThenNoCycleAndOnlyExposedTypesAreUsed() {
        ApplicationModules modules = ApplicationModules.of(DispatchFlowApplication.class);

        Set<String> detected = modules.stream()
                .map(module -> module.getIdentifier().toString())
                .collect(Collectors.toCollection(TreeSet::new));

        assertThat(detected).as("the modules Spring Modulith detects").isEqualTo(expectedModules());
        modules.verify();
    }

    /**
     * Modulith merges named interfaces that share a name, so a stray {@code @NamedInterface("api")}
     * on another package, or on a type, would quietly publish its types; this reads Modulith's own
     * model, which counts both.
     */
    @Test
    void GivenTheModulesAsModulithSeesThem_WhenTheirNamedInterfacesAreRead_ThenEachCoversOnlyItsOwnPackage() {
        Map<String, Map<String, Set<String>>> published = new TreeMap<>();
        Map<String, Map<String, Set<String>>> allowed = new TreeMap<>();
        ApplicationModules.of(DispatchFlowApplication.class).stream().forEach(module -> {
            String name = module.getIdentifier().toString();
            Map<String, Set<String>> packages = publishedPackagesOf(module);
            published.put(name, packages);
            Map<String, Set<String>> own = new TreeMap<>();
            expectedInterfacesOf(name)
                    .forEach((interfaceName, ownPackage) -> own.put(
                            interfaceName,
                            packages.getOrDefault(interfaceName, Set.of()).isEmpty() ? Set.of() : Set.of(ownPackage)));
            allowed.put(name, own);
        });

        assertThat(published).isEqualTo(allowed);
    }

    @Test
    void GivenTheModuleGraph_WhenComparedWithEachModulesAllowedDependencies_ThenTheyAgree()
            throws ClassNotFoundException {
        Map<String, Set<String>> declared = new TreeMap<>();
        Map<String, Set<String>> expected = new TreeMap<>();
        for (String module : ApplicationRules.MODULE_GRAPH.keySet()) {
            declared.put(module, declaredDependencies(module));
            expected.put(module, expectedDependencies(module));
        }
        declared.put(WEB, declaredDependencies(WEB));
        expected.put(WEB, expectedWebDependencies());
        declared.put(KERNEL, declaredDependencies(KERNEL));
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
