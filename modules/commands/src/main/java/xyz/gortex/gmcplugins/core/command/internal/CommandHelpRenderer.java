// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandNode;
import xyz.gortex.gmcplugins.core.command.CommandSubject;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.localization.LocalizationService;
import xyz.gortex.gmcplugins.core.localization.MessageArguments;
import xyz.gortex.gmcplugins.core.localization.MessageKey;
import xyz.gortex.gmcplugins.core.permission.PermissionContexts;
import xyz.gortex.gmcplugins.core.permission.PermissionRequest;
import xyz.gortex.gmcplugins.core.permission.PermissionService;

/** Generates deterministic localized help from the active command tree. */
public final class CommandHelpRenderer {
    private final PermissionService permissions;
    private final LocalizationService localization;

    public CommandHelpRenderer(PermissionService permissions, LocalizationService localization) {
        this.permissions = Objects.requireNonNull(permissions, "permissions");
        this.localization = Objects.requireNonNull(localization, "localization");
    }

    public List<String> render(CommandDefinition definition, CommandSubject subject,
            LocaleContext localeContext) {
        List<String> output = new ArrayList<String>();
        walk(definition, definition.root(), subject, localeContext,
                "/" + definition.name(), output);
        return Collections.unmodifiableList(output);
    }

    private void walk(CommandDefinition definition, CommandNode node, CommandSubject subject,
            LocaleContext localeContext, String usage, List<String> output) {
        if (!visible(node, subject)) return;
        if (node.handler().isPresent()) {
            LocalizedMessage message = localization.message(
                    MessageKey.of(definition.namespace(), "command." + definition.name() + ".usage"),
                    MessageArguments.empty());
            output.add(usage + " — " + localization.renderPlain(message, localeContext));
        }
        List<CommandNode> children = new ArrayList<CommandNode>(node.children());
        children.sort(Comparator.comparing(CommandNode::name));
        for (CommandNode child : children) {
            String segment = child.argumentType().isPresent()
                    ? '<' + child.name() + '>'
                    : child.name();
            walk(definition, child, subject, localeContext, usage + ' ' + segment, output);
        }
    }

    private boolean visible(CommandNode node, CommandSubject subject) {
        String permission = node.permission().orElse(null);
        return permission == null || permissions.isAllowed(PermissionRequest.of(
                CommandExecutor.toPermissionSubject(subject), permission, PermissionContexts.empty()));
    }
}
