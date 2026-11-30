// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.command;

import java.util.Objects;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandInvocation;
import xyz.gortex.gmcplugins.core.command.CommandRegistration;
import xyz.gortex.gmcplugins.core.command.CommandResult;
import xyz.gortex.gmcplugins.core.command.CommandService;
import xyz.gortex.gmcplugins.core.command.SuggestionResult;

/**
 * Published command service: the runtime tree validates and owns the command, and every
 * accepted registration is mirrored into the platform command map until it is closed.
 */
public final class BridgingCommandService implements CommandService {
    private final CommandService delegate;
    private final CommandRegistrar registrar;
    private final BiConsumer<String, Throwable> failures;

    public BridgingCommandService(CommandService delegate, CommandRegistrar registrar,
            BiConsumer<String, Throwable> failures) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.registrar = Objects.requireNonNull(registrar, "registrar");
        this.failures = Objects.requireNonNull(failures, "failures");
    }

    @Override
    public CommandRegistration register(CommandDefinition definition) {
        CommandRegistration accepted = delegate.register(definition);
        AutoCloseable installed;
        try {
            installed = Objects.requireNonNull(registrar.install(accepted.definition()), "installation");
        } catch (RuntimeException failure) {
            accepted.close();
            throw failure;
        }
        return new BridgedRegistration(accepted, installed);
    }

    @Override
    public CompletionStage<CommandResult> execute(CommandInvocation invocation) {
        return delegate.execute(invocation);
    }

    @Override
    public CompletionStage<SuggestionResult> suggest(CommandInvocation invocation) {
        return delegate.suggest(invocation);
    }

    private final class BridgedRegistration implements CommandRegistration {
        private final CommandRegistration accepted;
        private final AutoCloseable installed;
        private final AtomicBoolean closed = new AtomicBoolean();

        private BridgedRegistration(CommandRegistration accepted, AutoCloseable installed) {
            this.accepted = accepted;
            this.installed = installed;
        }

        @Override public CommandDefinition definition() { return accepted.definition(); }

        @Override
        public void close() {
            if (!closed.compareAndSet(false, true)) return;
            try {
                installed.close();
            } catch (Exception failure) {
                failures.accept("Platform command removal failed: " + accepted.definition().name(), failure);
            } finally {
                accepted.close();
            }
        }
    }
}
