// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal.tree;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.command.ArgumentType;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandHandler;
import xyz.gortex.gmcplugins.core.command.CommandNode;
import xyz.gortex.gmcplugins.core.command.CommandRegistration;
import xyz.gortex.gmcplugins.core.command.CommandResult;
import xyz.gortex.gmcplugins.core.command.SuggestionProvider;
import xyz.gortex.gmcplugins.core.command.internal.argument.StandardArgumentTypes;

class CommandTreeTest {
    @Test
    void rejectsDuplicateChildrenAndRootAliasCollisions() {
        ImmutableCommandTree tree = new ImmutableCommandTree();
        CommandNode first = literal("mix", handler());
        assertThrows(IllegalArgumentException.class, () -> tree.register(definition(
                "alchemy", Collections.singleton("alc"),
                node("alchemy", null, Arrays.asList(first, first), null, null))));

        tree.register(definition("alchemy", Collections.singleton("alc"),
                node("alchemy", null, Collections.singletonList(first), null, null)));
        assertThrows(IllegalArgumentException.class, () -> tree.register(definition(
                "alc", Collections.<String>emptySet(), literal("alc", handler()))));
    }

    @Test
    void rejectsAmbiguousArgumentsMissingHandlerAndInvalidPermission() {
        ImmutableCommandTree tree = new ImmutableCommandTree();
        CommandNode first = node("one", StandardArgumentTypes.string(),
                Collections.<CommandNode>emptyList(), null, handler());
        CommandNode second = node("two", StandardArgumentTypes.integer(0, 2),
                Collections.<CommandNode>emptyList(), null, handler());
        assertThrows(IllegalArgumentException.class, () -> tree.register(definition(
                "ambiguous", Collections.<String>emptySet(),
                node("ambiguous", null, Arrays.asList(first, second), null, null))));
        assertThrows(IllegalArgumentException.class, () -> tree.register(definition(
                "missing", Collections.<String>emptySet(),
                node("missing", null, Collections.<CommandNode>emptyList(), null, null))));
        assertThrows(IllegalArgumentException.class, () -> tree.register(definition(
                "invalid", Collections.<String>emptySet(),
                node("invalid", null, Collections.<CommandNode>emptyList(), "Bad Node", handler()))));
    }

    @Test
    void registrationPublishesImmutableCopyAndCloseRemovesIt() {
        ImmutableCommandTree tree = new ImmutableCommandTree();
        CommandRegistration registration = tree.register(definition(
                "alchemy", Collections.singleton("alc"), literal("alchemy", handler())));

        assertEquals(1L, tree.snapshot().revision());
        assertTrue(tree.find("alchemy").isPresent());
        assertTrue(tree.find("alc").isPresent());
        assertThrows(UnsupportedOperationException.class,
                () -> registration.definition().aliases().add("other"));
        assertThrows(UnsupportedOperationException.class,
                () -> registration.definition().root().children().add(literal("x", handler())));
        registration.close();
        registration.close();
        assertEquals(2L, tree.snapshot().revision());
        assertFalse(tree.find("alchemy").isPresent());
    }

    private static CommandDefinition definition(String name, Set<String> aliases, CommandNode root) {
        return new CommandDefinition() {
            @Override public String namespace() { return "g-test"; }
            @Override public String name() { return name; }
            @Override public Set<String> aliases() { return aliases; }
            @Override public CommandNode root() { return root; }
        };
    }

    private static CommandNode literal(String name, CommandHandler handler) {
        return node(name, null, Collections.<CommandNode>emptyList(), null, handler);
    }

    private static CommandNode node(String name, ArgumentType<?> type, List<CommandNode> children,
            String permission, CommandHandler handler) {
        return new CommandNode() {
            @Override public String name() { return name; }
            @Override public Optional<ArgumentType<?>> argumentType() { return Optional.ofNullable(type); }
            @Override public boolean optional() { return false; }
            @Override public List<CommandNode> children() { return children; }
            @Override public Optional<String> permission() { return Optional.ofNullable(permission); }
            @Override public Optional<CommandHandler> handler() { return Optional.ofNullable(handler); }
            @Override public Optional<SuggestionProvider> suggestionProvider() { return Optional.empty(); }
        };
    }

    private static CommandHandler handler() {
        return (invocation, arguments) ->
                CompletableFuture.completedFuture(CommandResult.success(null));
    }
}
