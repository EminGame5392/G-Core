// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.command.CommandDefinition;
import xyz.gortex.gmcplugins.core.command.CommandHandler;
import xyz.gortex.gmcplugins.core.command.CommandNode;
import xyz.gortex.gmcplugins.core.command.CommandResult;
import xyz.gortex.gmcplugins.core.command.CommandSubject;
import xyz.gortex.gmcplugins.core.command.CommandSubjectType;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;

class CommandHelpRendererTest {
    @Test
    void helpIsLocalizedLexicalAndPermissionFiltered() {
        CommandHandler handler = (invocation, arguments) -> CompletableFuture.completedFuture(
                CommandResult.success(DefaultCommandServiceTest.message("ok")));
        CommandNode denied = DefaultCommandServiceTest.node(
                "secret", "g-test.secret", handler, Collections.emptyList(), null, null);
        CommandNode second = DefaultCommandServiceTest.node(
                "zeta", null, handler, Collections.emptyList(), null, null);
        CommandNode first = DefaultCommandServiceTest.node(
                "alpha", null, handler, Collections.emptyList(), null, null);
        CommandDefinition definition = DefaultCommandServiceTest.definition("alchemy",
                DefaultCommandServiceTest.node("alchemy", null, null,
                        Arrays.asList(second, denied, first), null, null));
        CommandHelpRenderer renderer = new CommandHelpRenderer(
                DefaultCommandServiceTest.permission(false),
                DefaultCommandServiceTest.localization());

        List<String> help = renderer.render(definition,
                CommandSubject.of(CommandSubjectType.PLAYER, "Alice", null),
                LocaleContext.of(null, null, new Locale("ru", "RU"), false));

        assertEquals(Arrays.asList(
                "/alchemy alpha — command.alchemy.usage",
                "/alchemy zeta — command.alchemy.usage"), help);
    }
}
