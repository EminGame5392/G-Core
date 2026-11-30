// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;

/** Immutable command input captured at an execution boundary. */
public final class CommandInvocation {
    private final CommandSubject subject;
    private final String command;
    private final List<String> input;
    private final LocaleContext localeContext;

    private CommandInvocation(
            CommandSubject subject,
            String command,
            List<String> input,
            LocaleContext localeContext) {
        this.subject = Objects.requireNonNull(subject, "subject");
        this.command = requireCommand(command);
        this.input = Collections.unmodifiableList(
                new ArrayList<String>(Objects.requireNonNull(input, "input")));
        for (String token : this.input) {
            Objects.requireNonNull(token, "token");
        }
        this.localeContext = Objects.requireNonNull(localeContext, "localeContext");
    }

    public static CommandInvocation of(
            CommandSubject subject,
            String command,
            List<String> input,
            LocaleContext localeContext) {
        return new CommandInvocation(subject, command, input, localeContext);
    }

    public CommandSubject subject() {
        return subject;
    }

    public String command() {
        return command;
    }

    public List<String> input() {
        return input;
    }

    public LocaleContext localeContext() {
        return localeContext;
    }

    private static String requireCommand(String value) {
        Objects.requireNonNull(value, "command");
        if (!value.matches("[a-z0-9][a-z0-9:_-]{0,127}")) {
            throw new IllegalArgumentException("command is invalid");
        }
        return value;
    }
}
