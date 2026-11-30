// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal.tree;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandRegistration;

/** Atomically publishes immutable command trees with a monotonic revision. */
public final class ImmutableCommandTree {
    private final CommandTreeValidator validator = new CommandTreeValidator();
    private final AtomicReference<Snapshot> active =
            new AtomicReference<Snapshot>(Snapshot.empty());

    public synchronized CommandRegistration register(CommandDefinition source) {
        CommandDefinition definition = validator.validate(source);
        Set<String> labels = labels(definition);
        Snapshot current = active.get();
        for (String label : labels) {
            if (current.commands().containsKey(label)) {
                throw new IllegalArgumentException("command label is already registered: " + label);
            }
        }
        Map<String, CommandDefinition> replacement =
                new LinkedHashMap<String, CommandDefinition>(current.commands());
        for (String label : labels) {
            replacement.put(label, definition);
        }
        active.set(Snapshot.of(current.revision() + 1L, replacement));
        return new CommandTreeRegistration(definition, () -> remove(definition));
    }

    public Optional<CommandDefinition> find(String label) {
        return Optional.ofNullable(active.get().commands().get(label));
    }

    public Snapshot snapshot() {
        return active.get();
    }

    private synchronized void remove(CommandDefinition definition) {
        Snapshot current = active.get();
        Map<String, CommandDefinition> replacement =
                new LinkedHashMap<String, CommandDefinition>(current.commands());
        if (replacement.values().removeIf(value -> value == definition)) {
            active.set(Snapshot.of(current.revision() + 1L, replacement));
        }
    }

    private static Set<String> labels(CommandDefinition definition) {
        Set<String> labels = new LinkedHashSet<String>();
        labels.add(definition.name());
        labels.addAll(definition.aliases());
        return labels;
    }

    public static final class Snapshot {
        private final long revision;
        private final Map<String, CommandDefinition> commands;

        private Snapshot(long revision, Map<String, CommandDefinition> commands) {
            this.revision = revision;
            this.commands = Collections.unmodifiableMap(
                    new LinkedHashMap<String, CommandDefinition>(commands));
        }

        private static Snapshot empty() {
            return new Snapshot(0L, Collections.<String, CommandDefinition>emptyMap());
        }

        private static Snapshot of(long revision, Map<String, CommandDefinition> commands) {
            return new Snapshot(revision, commands);
        }

        public long revision() {
            return revision;
        }

        public Map<String, CommandDefinition> commands() {
            return commands;
        }
    }
}
