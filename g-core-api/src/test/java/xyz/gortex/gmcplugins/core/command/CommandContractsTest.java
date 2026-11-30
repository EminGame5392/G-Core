// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.localization.MessageArguments;
import xyz.gortex.gmcplugins.core.localization.MessageKey;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

class CommandContractsTest {
    @Test
    void parsedArgumentsAreTypedAndImmutable() {
        Map<String, Object> source = new LinkedHashMap<String, Object>();
        source.put("radius", Integer.valueOf(250));
        ParsedArguments arguments = ParsedArguments.of(source);
        source.clear();

        assertEquals(Integer.valueOf(250), arguments.get("radius").get());
        assertEquals(Integer.valueOf(250), arguments.get("radius", Integer.class).get());
        assertFalse(arguments.get("radius", String.class).isPresent());
        assertFalse(ParsedArguments.empty().get("missing").isPresent());
        assertThrows(UnsupportedOperationException.class, () -> arguments.asMap().clear());
        assertThrows(
                IllegalArgumentException.class,
                () -> ParsedArguments.of(Collections.<String, Object>singletonMap("Bad", 1)));
    }

    @Test
    void invocationCopiesInputAndCarriesSubjectLocale() {
        UUID id = UUID.randomUUID();
        CommandSubject subject = CommandSubject.of(CommandSubjectType.PLAYER, "gortex", id);
        List<String> input = new ArrayList<String>(Arrays.asList("world", "250"));
        LocaleContext locale = LocaleContext.of(null, Locale.ENGLISH, Locale.ROOT, false);
        CommandInvocation invocation = CommandInvocation.of(subject, "g-rtp:rtp", input, locale);
        input.clear();

        assertEquals(CommandSubjectType.PLAYER, subject.type());
        assertEquals("gortex", subject.name());
        assertEquals(id, subject.uniqueId().get());
        assertSame(subject, invocation.subject());
        assertEquals("g-rtp:rtp", invocation.command());
        assertEquals(Arrays.asList("world", "250"), invocation.input());
        assertSame(locale, invocation.localeContext());
        assertThrows(UnsupportedOperationException.class, () -> invocation.input().clear());
        assertThrows(
                IllegalArgumentException.class,
                () -> CommandInvocation.of(subject, "Bad Command", input, locale));
        assertThrows(
                IllegalArgumentException.class,
                () -> CommandSubject.of(CommandSubjectType.CONSOLE, " ", null));
    }

    @Test
    void commandResultsKeepOnlyTheRelevantSide() {
        LocalizedMessage message = LocalizedMessage.of(
                MessageKey.of("g-rtp", "command.ready"), MessageArguments.empty());
        GCoreProblem problem = GCoreProblem.of("COMMAND_FAILED", "gcore.error.command");

        CommandResult success = CommandResult.success(message);
        CommandResult silent = CommandResult.success(null);
        CommandResult rejected = CommandResult.rejected(message);
        CommandResult failed = CommandResult.failure(problem);

        assertEquals(CommandResult.Status.SUCCESS, success.status());
        assertSame(message, success.message().get());
        assertFalse(silent.message().isPresent());
        assertEquals(CommandResult.Status.REJECTED, rejected.status());
        assertFalse(rejected.problem().isPresent());
        assertEquals(CommandResult.Status.FAILURE, failed.status());
        assertSame(problem, failed.problem().get());
        assertThrows(NullPointerException.class, () -> CommandResult.rejected(null));
    }

    @Test
    void suggestionResultsCopyValuesAndExposeFailures() {
        List<String> source = new ArrayList<String>(Arrays.asList("overworld", "nether"));
        SuggestionResult suggestions = SuggestionResult.of(source);
        source.clear();
        GCoreProblem problem = GCoreProblem.of("SUGGEST_FAILED", "gcore.error.suggest");
        SuggestionResult failed = SuggestionResult.failure(problem);

        assertTrue(suggestions.isSuccess());
        assertEquals(Arrays.asList("overworld", "nether"), suggestions.suggestions());
        assertFalse(suggestions.problem().isPresent());
        assertFalse(failed.isSuccess());
        assertSame(problem, failed.problem().get());
        assertTrue(failed.suggestions().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> suggestions.suggestions().clear());
    }
}
