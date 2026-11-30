// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal.tree;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.command.ArgumentType;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandHandler;
import xyz.gortex.gmcplugins.core.command.CommandNode;
import xyz.gortex.gmcplugins.core.command.SuggestionProvider;

/** Validates and deep-copies a command definition before publication. */
public final class CommandTreeValidator {
    private static final Pattern SEGMENT = Pattern.compile("[a-z0-9][a-z0-9_-]{0,63}");
    private static final Pattern PERMISSION =
            Pattern.compile("[a-z0-9][a-z0-9_-]*(?:\\.[a-z0-9][a-z0-9_-]*)+");

    public CommandDefinition validate(CommandDefinition source) {
        Objects.requireNonNull(source, "definition");
        String namespace = requireSegment(source.namespace(), "namespace");
        String name = requireSegment(source.name(), "name");
        Set<String> aliases = copyAliases(source.aliases(), name);
        CommandNode root = copyNode(Objects.requireNonNull(source.root(), "root"),
                new IdentityHashMap<CommandNode, Boolean>());
        if (!name.equals(root.name()) || root.argumentType().isPresent()) {
            throw new IllegalArgumentException("root must be a literal matching the command name");
        }
        return new Definition(namespace, name, aliases, root);
    }

    private static CommandNode copyNode(
            CommandNode source, IdentityHashMap<CommandNode, Boolean> visiting) {
        if (visiting.put(source, Boolean.TRUE) != null) {
            throw new IllegalArgumentException("command tree contains a cycle");
        }
        String name = requireSegment(source.name(), "node name");
        ArgumentType<?> argumentType = source.argumentType().orElse(null);
        if (argumentType != null) {
            requireArgumentTypeId(argumentType.id());
            Objects.requireNonNull(argumentType.examples(), "argument examples");
        }
        String permission = source.permission().orElse(null);
        if (permission != null && !PERMISSION.matcher(permission).matches()) {
            throw new IllegalArgumentException("permission node is invalid");
        }
        List<CommandNode> children = new ArrayList<CommandNode>();
        Set<String> literals = new LinkedHashSet<String>();
        boolean hasArgument = false;
        for (CommandNode childSource : Objects.requireNonNull(source.children(), "children")) {
            CommandNode child = copyNode(Objects.requireNonNull(childSource, "child"), visiting);
            if (child.argumentType().isPresent()) {
                if (hasArgument) throw new IllegalArgumentException("ambiguous argument siblings");
                hasArgument = true;
            } else if (!literals.add(child.name())) {
                throw new IllegalArgumentException("duplicate literal child: " + child.name());
            }
            children.add(child);
        }
        visiting.remove(source);
        CommandHandler handler = source.handler().orElse(null);
        if (children.isEmpty() && handler == null) {
            throw new IllegalArgumentException("leaf command node requires a handler");
        }
        return new Node(name, argumentType, source.optional(), children, permission, handler,
                source.suggestionProvider().orElse(null));
    }

    private static Set<String> copyAliases(Set<String> source, String name) {
        Set<String> aliases = new LinkedHashSet<String>();
        for (String alias : Objects.requireNonNull(source, "aliases")) {
            String checked = requireSegment(alias, "alias");
            if (name.equals(checked) || !aliases.add(checked)) {
                throw new IllegalArgumentException("duplicate command alias: " + checked);
            }
        }
        return Collections.unmodifiableSet(aliases);
    }

    private static String requireSegment(String value, String field) {
        Objects.requireNonNull(value, field);
        if (!SEGMENT.matcher(value).matches()) throw new IllegalArgumentException(field + " is invalid");
        return value;
    }

    private static void requireArgumentTypeId(String value) {
        Objects.requireNonNull(value, "argument type id");
        if (value.trim().isEmpty() || value.length() > 128) {
            throw new IllegalArgumentException("argument type id is invalid");
        }
    }

    private static final class Definition implements CommandDefinition {
        private final String namespace;
        private final String name;
        private final Set<String> aliases;
        private final CommandNode root;

        private Definition(String namespace, String name, Set<String> aliases, CommandNode root) {
            this.namespace = namespace;
            this.name = name;
            this.aliases = aliases;
            this.root = root;
        }
        @Override public String namespace() { return namespace; }
        @Override public String name() { return name; }
        @Override public Set<String> aliases() { return aliases; }
        @Override public CommandNode root() { return root; }
    }

    private static final class Node implements CommandNode {
        private final String name;
        private final ArgumentType<?> argumentType;
        private final boolean optional;
        private final List<CommandNode> children;
        private final String permission;
        private final CommandHandler handler;
        private final SuggestionProvider suggestions;

        private Node(String name, ArgumentType<?> argumentType, boolean optional,
                List<CommandNode> children, String permission, CommandHandler handler,
                SuggestionProvider suggestions) {
            this.name = name;
            this.argumentType = argumentType;
            this.optional = optional;
            this.children = Collections.unmodifiableList(new ArrayList<CommandNode>(children));
            this.permission = permission;
            this.handler = handler;
            this.suggestions = suggestions;
        }
        @Override public String name() { return name; }
        @Override public Optional<ArgumentType<?>> argumentType() { return Optional.ofNullable(argumentType); }
        @Override public boolean optional() { return optional; }
        @Override public List<CommandNode> children() { return children; }
        @Override public Optional<String> permission() { return Optional.ofNullable(permission); }
        @Override public Optional<CommandHandler> handler() { return Optional.ofNullable(handler); }
        @Override public Optional<SuggestionProvider> suggestionProvider() { return Optional.ofNullable(suggestions); }
    }
}
