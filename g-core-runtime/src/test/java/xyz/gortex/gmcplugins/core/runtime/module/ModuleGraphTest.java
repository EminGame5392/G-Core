// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

final class ModuleGraphTest {
    @Test
    void resolvesDependenciesBeforeDependentsWithStableTies() {
        GCoreModule database = module("database", "1.0.0");
        GCoreModule commands = module("commands", "1.0.0");
        GCoreModule admin = module(
                "admin",
                "1.0.0",
                required("database", "1.0.0", "2.0.0"),
                required("commands", "1.0.0", "2.0.0"));

        List<GCoreModule> startupOrder = ModuleGraph.resolve(
                        Arrays.asList(admin, database, commands))
                .startupOrder();

        assertEquals(Arrays.asList(commands, database, admin), startupOrder);
        assertThrows(UnsupportedOperationException.class, () -> startupOrder.add(admin));
    }

    @Test
    void shuffledInputAlwaysProducesTheSameOrder() {
        List<GCoreModule> modules = Arrays.asList(
                module("delta", "1.0.0", required("beta", "1.0.0", "2.0.0")),
                module("alpha", "1.0.0"),
                module("charlie", "1.0.0", required("alpha", "1.0.0", "2.0.0")),
                module("beta", "1.0.0"));

        for (int seed = 0; seed < 50; seed++) {
            List<GCoreModule> shuffled = new ArrayList<GCoreModule>(modules);
            Collections.shuffle(shuffled, new Random(seed));

            assertEquals(
                    Arrays.asList("alpha", "beta", "charlie", "delta"),
                    ids(ModuleGraph.resolve(shuffled).startupOrder()));
        }
    }

    @Test
    void rejectsDuplicateModuleIdsWithStableDiagnostics() {
        ModuleGraphException exception = assertThrows(
                ModuleGraphException.class,
                () -> ModuleGraph.resolve(Arrays.asList(
                        module("worker", "1.0.0"), module("worker", "1.1.0"))));

        assertEquals(ModuleGraphException.DUPLICATE_MODULE_ID, exception.code());
        assertEquals("worker", exception.technicalContext().get("module"));
    }

    @Test
    void rejectsMissingRequiredDependency() {
        GCoreModule admin = module(
                "admin", "1.0.0", required("database", "1.0.0", "2.0.0"));

        ModuleGraphException exception = assertThrows(
                ModuleGraphException.class,
                () -> ModuleGraph.resolve(Collections.singletonList(admin)));

        assertEquals(ModuleGraphException.MISSING_REQUIRED_DEPENDENCY, exception.code());
        assertEquals("admin", exception.technicalContext().get("module"));
        assertEquals("database", exception.technicalContext().get("dependency"));
    }

    @Test
    void permitsAbsentOptionalDependency() {
        GCoreModule admin = module(
                "admin", "1.0.0", optional("metrics", "1.0.0", "2.0.0"));

        assertEquals(
                Collections.singletonList(admin),
                ModuleGraph.resolve(Collections.singletonList(admin)).startupOrder());
    }

    @Test
    void ordersPresentOptionalDependencyBeforeItsConsumer() {
        GCoreModule metrics = module("metrics", "1.2.0");
        GCoreModule admin = module(
                "admin", "1.0.0", optional("metrics", "1.0.0", "2.0.0"));

        assertEquals(
                Arrays.asList(metrics, admin),
                ModuleGraph.resolve(Arrays.asList(admin, metrics)).startupOrder());
    }

    @Test
    void rejectsIncompatibleDependencyVersion() {
        GCoreModule database = module("database", "2.0.0");
        GCoreModule admin = module(
                "admin", "1.0.0", required("database", "1.0.0", "2.0.0"));

        ModuleGraphException exception = assertThrows(
                ModuleGraphException.class,
                () -> ModuleGraph.resolve(Arrays.asList(admin, database)));

        assertEquals(ModuleGraphException.INCOMPATIBLE_DEPENDENCY_VERSION, exception.code());
        assertEquals("2.0.0", exception.technicalContext().get("actualVersion"));
    }

    @Test
    void reportsDirectCycleWithClosedPath() {
        GCoreModule loop = module("loop", "1.0.0", required("loop", "1.0.0", "2.0.0"));

        ModuleGraphException exception = assertThrows(
                ModuleGraphException.class,
                () -> ModuleGraph.resolve(Collections.singletonList(loop)));

        assertEquals(ModuleGraphException.DEPENDENCY_CYCLE, exception.code());
        assertEquals("loop -> loop", exception.technicalContext().get("cycle"));
    }

    @Test
    void reportsDeterministicFullPathForMultiNodeCycle() {
        List<GCoreModule> modules = Arrays.asList(
                module("charlie", "1.0.0", required("alpha", "1.0.0", "2.0.0")),
                module("alpha", "1.0.0", required("bravo", "1.0.0", "2.0.0")),
                module("bravo", "1.0.0", required("charlie", "1.0.0", "2.0.0")));

        for (int seed = 0; seed < 20; seed++) {
            List<GCoreModule> shuffled = new ArrayList<GCoreModule>(modules);
            Collections.shuffle(shuffled, new Random(seed));

            ModuleGraphException exception = assertThrows(
                    ModuleGraphException.class, () -> ModuleGraph.resolve(shuffled));

            assertEquals(ModuleGraphException.DEPENDENCY_CYCLE, exception.code());
            assertEquals(
                    "alpha -> bravo -> charlie -> alpha",
                    exception.technicalContext().get("cycle"));
        }
    }

    @Test
    void followsSemVerPrecedenceAndPreservesMetadata() {
        ModuleVersion alpha = ModuleVersion.parse("1.2.3-alpha.1+linux");
        ModuleVersion release = ModuleVersion.parse("1.2.3+build.7");
        ModuleVersion otherBuild = ModuleVersion.parse("1.2.3+build.8");

        assertTrue(alpha.compareTo(release) < 0);
        assertEquals(0, release.compareTo(otherBuild));
        assertEquals("1.2.3-alpha.1+linux", alpha.toString());
        assertEquals("1.2.3+build.7", release.toString());
    }

    @Test
    void followsSemVerPreReleaseIdentifierRules() {
        List<ModuleVersion> versions = Arrays.asList(
                ModuleVersion.parse("1.0.0-alpha"),
                ModuleVersion.parse("1.0.0-alpha.1"),
                ModuleVersion.parse("1.0.0-alpha.beta"),
                ModuleVersion.parse("1.0.0-beta"),
                ModuleVersion.parse("1.0.0-beta.2"),
                ModuleVersion.parse("1.0.0-beta.11"),
                ModuleVersion.parse("1.0.0-rc.1"),
                ModuleVersion.parse("1.0.0"));

        for (int index = 0; index < versions.size() - 1; index++) {
            assertTrue(versions.get(index).compareTo(versions.get(index + 1)) < 0);
        }
        assertTrue(ModuleVersion.parse("1.0.0").compareTo(ModuleVersion.parse("1.0.1")) < 0);
    }

    @Test
    void versionEqualityUsesSemVerPrecedenceIdentity() {
        ModuleVersion version = ModuleVersion.parse("1.2.3-alpha+linux");
        ModuleVersion samePrecedence = ModuleVersion.parse("1.2.3-alpha+windows");

        assertTrue(version.equals(version));
        assertEquals(version, samePrecedence);
        assertEquals(version.hashCode(), samePrecedence.hashCode());
        assertFalse(version.equals("1.2.3-alpha"));
    }

    @Test
    void validatesModuleValueObjects() {
        ModuleId moduleId = ModuleId.of("valid-module");

        assertEquals("valid-module", moduleId.value());
        assertThrows(IllegalArgumentException.class, () -> ModuleId.of("Invalid Module"));
        assertThrows(
                IllegalArgumentException.class,
                () -> ModuleDependency.required(
                        moduleId,
                        ModuleVersion.parse("1.0.0"),
                        ModuleVersion.parse("1.0.0")));

        ModuleDependency duplicate = required("dependency", "1.0.0", "2.0.0");
        assertThrows(
                IllegalArgumentException.class,
                () -> ModuleDescriptor.of(
                        moduleId,
                        ModuleVersion.parse("1.0.0"),
                        Arrays.asList(duplicate, duplicate)));
    }

    @Test
    void rejectsInvalidSemVerForms() {
        assertThrows(IllegalArgumentException.class, () -> ModuleVersion.parse("1.2"));
        assertThrows(IllegalArgumentException.class, () -> ModuleVersion.parse("01.2.3"));
        assertThrows(IllegalArgumentException.class, () -> ModuleVersion.parse("1.2.3-01"));
        assertThrows(IllegalArgumentException.class, () -> ModuleVersion.parse("1.2.3+"));
    }

    private static GCoreModule module(
            String id, String version, ModuleDependency... dependencies) {
        ModuleDescriptor descriptor = ModuleDescriptor.of(
                ModuleId.of(id), ModuleVersion.parse(version), Arrays.asList(dependencies));
        return new TestModule(descriptor);
    }

    private static ModuleDependency required(
            String id, String minimumInclusive, String maximumExclusive) {
        return ModuleDependency.required(
                ModuleId.of(id),
                ModuleVersion.parse(minimumInclusive),
                ModuleVersion.parse(maximumExclusive));
    }

    private static ModuleDependency optional(
            String id, String minimumInclusive, String maximumExclusive) {
        return ModuleDependency.optional(
                ModuleId.of(id),
                ModuleVersion.parse(minimumInclusive),
                ModuleVersion.parse(maximumExclusive));
    }

    private static List<String> ids(List<GCoreModule> modules) {
        return modules.stream()
                .map(module -> module.descriptor().id().toString())
                .collect(Collectors.toList());
    }

    private static final class TestModule implements GCoreModule {
        private final ModuleDescriptor descriptor;

        private TestModule(ModuleDescriptor descriptor) {
            this.descriptor = descriptor;
        }

        @Override
        public ModuleDescriptor descriptor() {
            return descriptor;
        }

        @Override
        public void initialize(ModuleContext context) {
        }

        @Override
        public void start() {
        }

        @Override
        public void stop() {
        }
    }
}
