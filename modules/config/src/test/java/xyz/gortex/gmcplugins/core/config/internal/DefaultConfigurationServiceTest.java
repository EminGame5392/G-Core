// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.gortex.gmcplugins.core.config.ConfigNode;
import xyz.gortex.gmcplugins.core.config.ConfigNodes;
import xyz.gortex.gmcplugins.core.config.ConfigValidation;
import xyz.gortex.gmcplugins.core.config.ConfigurationDefinition;
import xyz.gortex.gmcplugins.core.config.ConfigurationRegistration;
import xyz.gortex.gmcplugins.core.config.ConfigurationSchema;
import xyz.gortex.gmcplugins.core.config.MigrationStep;
import xyz.gortex.gmcplugins.core.config.ReloadResult;
import xyz.gortex.gmcplugins.core.config.Schemas;
import xyz.gortex.gmcplugins.core.config.internal.yaml.SafeYamlReader;
import xyz.gortex.gmcplugins.core.config.internal.yaml.YamlSecurityLimits;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;
import xyz.gortex.gmcplugins.core.runtime.reload.ReloadCoordinator;
import xyz.gortex.gmcplugins.core.runtime.reload.RuntimeRevision;

class DefaultConfigurationServiceTest {
    @TempDir Path root;

    @Test
    void validReloadPublishesTypedSnapshot() throws Exception {
        write("schema-version: 2\nvalue: ready\n");
        DefaultConfigurationService service = service(Runnable::run);
        ConfigurationRegistration<Box> registration = service.register(definition());

        ReloadResult result = service.reloadAll().toCompletableFuture().join();

        assertTrue(result.applied());
        assertEquals("ready", registration.snapshot().value().value);
        assertEquals(2, registration.snapshot().schemaVersion());
        assertEquals(result.activeRevision(), registration.snapshot().revision());
    }

    @Test
    void migrationFailureKeepsCurrentSnapshot() throws Exception {
        write("schema-version: 2\nvalue: ready\n");
        DefaultConfigurationService service = service(Runnable::run);
        ConfigurationRegistration<Box> registration = service.register(definition());
        assertTrue(service.reloadAll().toCompletableFuture().join().applied());
        Box previous = registration.snapshot().value();
        write("schema-version: 2\nvalue: invalid\n");

        ReloadResult result = service.reloadAll().toCompletableFuture().join();

        assertFalse(result.applied());
        assertEquals("CONFIG_VALUE_INVALID", result.problem().get().code());
        assertEquals(previous.value, registration.snapshot().value().value);
        assertEquals(1L, registration.snapshot().revision());
    }

    @Test
    void versionOneMigratesBeforeDecode() throws Exception {
        write("schema-version: 1\nlegacy: migrated\n");
        DefaultConfigurationService service = service(Runnable::run);
        ConfigurationRegistration<Box> registration = service.register(definition());

        assertTrue(service.reloadAll().toCompletableFuture().join().applied());
        assertEquals("migrated", registration.snapshot().value().value);
    }

    @Test
    void migratedFileIsWrittenOnlyAfterExplicitRequest() throws Exception {
        String original = "schema-version: 1\nlegacy: migrated\n";
        write(original);
        DefaultConfigurationService service = service(Runnable::run);
        ConfigurationRegistration<Box> registration = service.register(definition());
        assertTrue(service.reloadAll().toCompletableFuture().join().applied());
        Path target = root.resolve("g-test/main.yml");
        assertEquals(original, new String(Files.readAllBytes(target), StandardCharsets.UTF_8));

        GCoreResult<Path> written = registration.writeMigrated().toCompletableFuture().join();

        assertTrue(written.isSuccess());
        GCoreResult<ConfigNode> parsed = new SafeYamlReader().read(
                Files.readAllBytes(target), YamlSecurityLimits.defaults());
        assertEquals("2", parsed.value().get().mapping().get("schema-version").scalar().get());
        assertEquals("migrated", parsed.value().get().mapping().get("value").scalar().get());
    }

    @Test
    void explicitWriteRefusesToOverwriteChangesMadeAfterReload() throws Exception {
        write("schema-version: 1\nlegacy: migrated\n");
        DefaultConfigurationService service = service(Runnable::run);
        ConfigurationRegistration<Box> registration = service.register(definition());
        assertTrue(service.reloadAll().toCompletableFuture().join().applied());
        write("schema-version: 2\nvalue: operator-change\n");

        GCoreResult<Path> written = registration.writeMigrated().toCompletableFuture().join();

        assertFalse(written.isSuccess());
        assertEquals("CONFIG_SOURCE_CHANGED", written.problem().get().code());
        assertEquals(
                "schema-version: 2\nvalue: operator-change\n",
                new String(
                        Files.readAllBytes(root.resolve("g-test/main.yml")),
                        StandardCharsets.UTF_8));
    }

    @Test
    void duplicateRegistrationAndSnapshotBeforeLoadAreRejected() {
        DefaultConfigurationService service = service(Runnable::run);
        ConfigurationRegistration<Box> registration = service.register(definition());

        assertThrows(IllegalStateException.class, registration::snapshot);
        assertThrows(IllegalArgumentException.class, () -> service.register(definition()));
        registration.close();
        assertThrows(IllegalStateException.class, registration::snapshot);
        service.register(definition());
    }

    @Test
    void fileWorkIsDispatchedToInjectedExecutor() throws Exception {
        write("schema-version: 2\nvalue: ready\n");
        int[] dispatches = new int[1];
        Executor executor = command -> {
            dispatches[0]++;
            command.run();
        };
        DefaultConfigurationService service = service(executor);
        service.register(definition());

        service.reloadAll().toCompletableFuture().join();

        assertEquals(1, dispatches[0]);
    }

    private DefaultConfigurationService service(Executor executor) {
        return new DefaultConfigurationService(
                root,
                executor,
                new ReloadCoordinator(RuntimeRevision.empty()));
    }

    private ConfigurationDefinition<Box> definition() {
        ConfigurationSchema<Box> base = Schemas.object(Box::new)
                .required("value", Schemas.string(), Box::value)
                .build(value -> value);
        ConfigurationSchema<Box> schema = Schemas.validated(base, value ->
                "invalid".equals(value.value)
                        ? ConfigValidation.invalid(java.util.Collections.singletonList(
                                GCoreProblem.of(
                                        "CONFIG_VALUE_INVALID", "plugin.error.value-invalid")))
                        : ConfigValidation.valid());
        MigrationStep migration = new MigrationStep() {
            @Override
            public int fromVersion() {
                return 1;
            }

            @Override
            public int toVersion() {
                return 2;
            }

            @Override
            public GCoreResult<ConfigNode> migrate(ConfigNode source) {
                Map<String, ConfigNode> values = new LinkedHashMap<String, ConfigNode>();
                values.put("schema-version", ConfigNodes.scalar("2"));
                values.put("value", source.mapping().get("legacy"));
                return GCoreResult.success(ConfigNodes.mapping(values));
            }
        };
        return ConfigurationDefinition.of("g-test", "main", 2, schema)
                .withMigrations(java.util.Collections.singletonList(migration));
    }

    private void write(String value) throws Exception {
        Path directory = root.resolve("g-test");
        Files.createDirectories(directory);
        Files.write(directory.resolve("main.yml"), value.getBytes(StandardCharsets.UTF_8));
    }

    static final class Box {
        private String value;

        void value(String value) {
            this.value = value;
        }
    }
}
