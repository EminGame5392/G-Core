// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.LinkOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import xyz.gortex.gmcplugins.core.config.ConfigNode;
import xyz.gortex.gmcplugins.core.config.ConfigNodeType;
import xyz.gortex.gmcplugins.core.config.ConfigNodes;
import xyz.gortex.gmcplugins.core.config.ConfigValidation;
import xyz.gortex.gmcplugins.core.config.ConfigurationDefinition;
import xyz.gortex.gmcplugins.core.config.ConfigurationRegistration;
import xyz.gortex.gmcplugins.core.config.ConfigurationService;
import xyz.gortex.gmcplugins.core.config.ConfigurationSnapshot;
import xyz.gortex.gmcplugins.core.config.ReloadResult;
import xyz.gortex.gmcplugins.core.config.internal.io.AtomicConfigWriter;
import xyz.gortex.gmcplugins.core.config.internal.migration.MigrationChain;
import xyz.gortex.gmcplugins.core.config.internal.yaml.SafeYamlReader;
import xyz.gortex.gmcplugins.core.config.internal.yaml.SafeYamlWriter;
import xyz.gortex.gmcplugins.core.config.internal.yaml.YamlSecurityLimits;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;
import xyz.gortex.gmcplugins.core.runtime.reload.ReloadCandidate;
import xyz.gortex.gmcplugins.core.runtime.reload.ReloadCoordinator;
import xyz.gortex.gmcplugins.core.runtime.reload.ReloadParticipantRegistration;
import xyz.gortex.gmcplugins.core.runtime.reload.RevisionKey;
import xyz.gortex.gmcplugins.core.runtime.reload.RuntimeRevision;

/** Default configuration service backed by versioned YAML files. */
public final class DefaultConfigurationService implements ConfigurationService, AutoCloseable {
    private static final RevisionKey<ConfigurationRevision> REVISION_KEY =
            RevisionKey.of("configuration", ConfigurationRevision.class);

    private final Path rootDirectory;
    private final Executor executor;
    private final ReloadCoordinator coordinator;
    private final SafeYamlReader yamlReader;
    private final YamlSecurityLimits limits;
    private final MigrationChain migrationChain;
    private final SafeYamlWriter yamlWriter;
    private final AtomicConfigWriter configWriter;
    private final ReloadParticipantRegistration participantRegistration;
    private final Map<String, Entry<?>> entries = new LinkedHashMap<String, Entry<?>>();
    private boolean closed;

    public DefaultConfigurationService(
            Path rootDirectory, Executor executor, ReloadCoordinator coordinator) {
        this(
                rootDirectory,
                executor,
                coordinator,
                new SafeYamlReader(),
                YamlSecurityLimits.defaults(),
                new MigrationChain(),
                new SafeYamlWriter(),
                new AtomicConfigWriter());
    }

    DefaultConfigurationService(
            Path rootDirectory,
            Executor executor,
            ReloadCoordinator coordinator,
            SafeYamlReader yamlReader,
            YamlSecurityLimits limits,
            MigrationChain migrationChain,
            SafeYamlWriter yamlWriter,
            AtomicConfigWriter configWriter) {
        this.rootDirectory = Objects.requireNonNull(rootDirectory, "rootDirectory")
                .toAbsolutePath()
                .normalize();
        this.executor = Objects.requireNonNull(executor, "executor");
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
        this.yamlReader = Objects.requireNonNull(yamlReader, "yamlReader");
        this.limits = Objects.requireNonNull(limits, "limits");
        this.migrationChain = Objects.requireNonNull(migrationChain, "migrationChain");
        this.yamlWriter = Objects.requireNonNull(yamlWriter, "yamlWriter");
        this.configWriter = Objects.requireNonNull(configWriter, "configWriter");
        this.participantRegistration = coordinator.register("configuration", this::prepare);
    }

    @Override
    public synchronized <T> ConfigurationRegistration<T> register(
            ConfigurationDefinition<T> definition) {
        ensureOpen();
        ConfigurationDefinition<T> checked = Objects.requireNonNull(definition, "definition");
        String id = checked.pluginId() + '/' + checked.name();
        if (entries.containsKey(id)) {
            throw new IllegalArgumentException("Configuration is already registered: " + id);
        }
        DefaultConfigurationRegistration<T> registration =
                new DefaultConfigurationRegistration<T>(this, id);
        Path path = rootDirectory.resolve(checked.pluginId()).resolve(checked.name() + ".yml")
                .normalize();
        if (!path.startsWith(rootDirectory)) {
            throw new IllegalArgumentException("Configuration path escapes the root directory");
        }
        entries.put(id, new Entry<T>(id, path, checked, registration));
        return registration;
    }

    @Override
    public CompletionStage<ReloadResult> reloadAll() {
        synchronized (this) {
            ensureOpen();
        }
        return coordinator.reload();
    }

    @SuppressWarnings("unchecked")
    synchronized <T> ConfigurationSnapshot<T> snapshot(String id) {
        Entry<?> entry = entries.get(id);
        if (entry == null) {
            throw new IllegalStateException("Configuration is not registered: " + id);
        }
        ConfigurationRevision revision = coordinator.current().find(REVISION_KEY).orElse(null);
        if (revision == null || !revision.snapshots.containsKey(id)) {
            throw new IllegalStateException("Configuration has no active snapshot: " + id);
        }
        return (ConfigurationSnapshot<T>) revision.snapshots.get(id);
    }

    synchronized void remove(String id, DefaultConfigurationRegistration<?> registration) {
        Entry<?> entry = entries.get(id);
        if (entry != null && entry.registration == registration) {
            entries.remove(id);
        }
    }

    CompletionStage<GCoreResult<Path>> writeMigrated(String id) {
        Entry<?> entry;
        ConfigNode tree;
        byte[] sourceDigest;
        synchronized (this) {
            ensureOpen();
            entry = entries.get(id);
            if (entry == null) {
                throw new IllegalStateException("Configuration is not registered: " + id);
            }
            ConfigurationRevision revision = coordinator.current().find(REVISION_KEY).orElse(null);
            if (revision == null || !revision.trees.containsKey(id)) {
                throw new IllegalStateException("Configuration has no migrated candidate: " + id);
            }
            tree = revision.trees.get(id);
            sourceDigest = revision.sourceDigests.get(id).clone();
        }
        Entry<?> checkedEntry = entry;
        ConfigNode checkedTree = tree;
        byte[] checkedDigest = sourceDigest;
        return CompletableFuture.supplyAsync(
                () -> writeIfUnchanged(checkedEntry, checkedTree, checkedDigest),
                executor);
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        entries.clear();
        participantRegistration.close();
    }

    private CompletionStage<GCoreResult<ReloadCandidate>> prepare(RuntimeRevision current) {
        List<Entry<?>> snapshot;
        synchronized (this) {
            snapshot = Collections.unmodifiableList(new ArrayList<Entry<?>>(entries.values()));
        }
        return CompletableFuture.supplyAsync(() -> prepareRevision(current, snapshot), executor);
    }

    private GCoreResult<ReloadCandidate> prepareRevision(
            RuntimeRevision current, List<Entry<?>> registrations) {
        Map<String, ConfigurationSnapshot<?>> snapshots =
                new LinkedHashMap<String, ConfigurationSnapshot<?>>();
        Map<String, ConfigNode> trees = new LinkedHashMap<String, ConfigNode>();
        Map<String, byte[]> sourceDigests = new LinkedHashMap<String, byte[]>();
        for (Entry<?> entry : registrations) {
            GCoreResult<LoadedConfiguration> loaded = load(entry, current.number() + 1L);
            if (!loaded.isSuccess()) {
                return GCoreResult.failure(loaded.problem().get());
            }
            snapshots.put(entry.id, loaded.value().get().snapshot);
            trees.put(entry.id, loaded.value().get().tree);
            sourceDigests.put(entry.id, loaded.value().get().sourceDigest);
        }
        synchronized (this) {
            if (closed) {
                return failure("CONFIG_SERVICE_CLOSED", "gcore.error.config.service-closed");
            }
        }
        return GCoreResult.success(
                ReloadCandidate.of(
                        REVISION_KEY,
                        new ConfigurationRevision(snapshots, trees, sourceDigests)));
    }

    private GCoreResult<LoadedConfiguration> load(Entry<?> entry, long revision) {
        byte[] input;
        try {
            if (!Files.isRegularFile(entry.path, LinkOption.NOFOLLOW_LINKS)) {
                return failure("CONFIG_FILE", "gcore.error.config.file");
            }
            input = readBounded(entry.path, limits.maxFileBytes());
            if (input == null) {
                return failure("CONFIG_FILE", "gcore.error.config.file");
            }
        } catch (IOException error) {
            return failure("CONFIG_FILE", "gcore.error.config.file");
        }
        GCoreResult<ConfigNode> parsed = yamlReader.read(input, limits);
        if (!parsed.isSuccess()) {
            return GCoreResult.failure(parsed.problem().get());
        }
        GCoreResult<ConfigNode> migrated = migrationChain.migrate(
                parsed.value().get(), entry.definition.version(), entry.definition.migrations());
        if (!migrated.isSuccess()) {
            return GCoreResult.failure(migrated.problem().get());
        }
        GCoreResult<ConfigurationSnapshot<?>> decoded =
                decode(entry, withoutVersion(migrated.value().get()), revision);
        return decoded.isSuccess()
                ? GCoreResult.success(
                        new LoadedConfiguration(
                                decoded.value().get(), migrated.value().get(), digest(input)))
                : GCoreResult.<LoadedConfiguration>failure(decoded.problem().get());
    }

    private GCoreResult<Path> writeIfUnchanged(
            Entry<?> entry, ConfigNode tree, byte[] expectedDigest) {
        byte[] current;
        try {
            current = readBounded(entry.path, limits.maxFileBytes());
        } catch (IOException error) {
            return failure("CONFIG_FILE", "gcore.error.config.file");
        }
        if (current == null || !Arrays.equals(expectedDigest, digest(current))) {
            return failure("CONFIG_SOURCE_CHANGED", "gcore.error.config.source-changed");
        }
        return configWriter.write(
                entry.path, yamlWriter.write(tree), entry.definition.version());
    }

    private static byte[] readBounded(Path path, int limit) throws IOException {
        try (InputStream input = Files.newInputStream(path);
                ByteArrayOutputStream output = new ByteArrayOutputStream(Math.min(limit, 8192))) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = input.read(buffer)) >= 0) {
                total += read;
                if (total > limit) {
                    return null;
                }
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        }
    }

    private static byte[] digest(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    private static <T> GCoreResult<ConfigurationSnapshot<?>> decode(
            Entry<T> entry, ConfigNode node, long revision) {
        ConfigValidation nodeValidation = entry.definition.schema().validateNode(node);
        if (!nodeValidation.isValid()) {
            return GCoreResult.failure(nodeValidation.problems().get(0));
        }
        GCoreResult<T> decoded = entry.definition.schema().decode(node);
        if (!decoded.isSuccess()) {
            return GCoreResult.failure(decoded.problem().get());
        }
        return GCoreResult.<ConfigurationSnapshot<?>>success(ConfigurationSnapshot.of(
                decoded.value().get(), revision, entry.definition.version()));
    }

    private static ConfigNode withoutVersion(ConfigNode node) {
        if (node.type() != ConfigNodeType.MAPPING) {
            return node;
        }
        Map<String, ConfigNode> values =
                new LinkedHashMap<String, ConfigNode>(node.mapping());
        values.remove("schema-version");
        return ConfigNodes.mapping(values);
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("Configuration service is closed");
        }
    }

    private static <T> GCoreResult<T> failure(String code, String messageKey) {
        return GCoreResult.failure(GCoreProblem.of(code, messageKey));
    }

    private static final class Entry<T> {
        private final String id;
        private final Path path;
        private final ConfigurationDefinition<T> definition;
        private final DefaultConfigurationRegistration<T> registration;

        private Entry(
                String id,
                Path path,
                ConfigurationDefinition<T> definition,
                DefaultConfigurationRegistration<T> registration) {
            this.id = id;
            this.path = path;
            this.definition = definition;
            this.registration = registration;
        }
    }

    private static final class ConfigurationRevision {
        private final Map<String, ConfigurationSnapshot<?>> snapshots;
        private final Map<String, ConfigNode> trees;
        private final Map<String, byte[]> sourceDigests;

        private ConfigurationRevision(
                Map<String, ConfigurationSnapshot<?>> snapshots,
                Map<String, ConfigNode> trees,
                Map<String, byte[]> sourceDigests) {
            this.snapshots = Collections.unmodifiableMap(
                    new LinkedHashMap<String, ConfigurationSnapshot<?>>(snapshots));
            this.trees = Collections.unmodifiableMap(
                    new LinkedHashMap<String, ConfigNode>(trees));
            Map<String, byte[]> digestCopies = new LinkedHashMap<String, byte[]>();
            for (Map.Entry<String, byte[]> entry : sourceDigests.entrySet()) {
                digestCopies.put(entry.getKey(), entry.getValue().clone());
            }
            this.sourceDigests = Collections.unmodifiableMap(digestCopies);
        }
    }

    private static final class LoadedConfiguration {
        private final ConfigurationSnapshot<?> snapshot;
        private final ConfigNode tree;
        private final byte[] sourceDigest;

        private LoadedConfiguration(
                ConfigurationSnapshot<?> snapshot, ConfigNode tree, byte[] sourceDigest) {
            this.snapshot = snapshot;
            this.tree = tree;
            this.sourceDigest = sourceDigest.clone();
        }
    }
}
