// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal.argument;

import java.util.List;
import java.util.Objects;
import xyz.gortex.gmcplugins.core.command.ArgumentType;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

public final class CommandParser {
    public <T> GCoreResult<ParsedValue<T>> parse(ArgumentType<T> type, List<String> tokens, int offset) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(tokens, "tokens");
        if (offset < 0 || offset >= tokens.size()) return invalid();
        int consumed = type instanceof StandardArgumentTypes.Greedy ? tokens.size() - offset : 1;
        String input = type instanceof StandardArgumentTypes.Greedy
                ? String.join(" ", tokens.subList(offset, tokens.size())) : tokens.get(offset);
        GCoreResult<T> parsed;
        try {
            parsed = Objects.requireNonNull(type.parse(input), "parse result");
        } catch (RuntimeException error) {
            return invalid();
        }
        return parsed.isSuccess()
                ? GCoreResult.success(ParsedValue.of(parsed.value().get(), consumed))
                : GCoreResult.<ParsedValue<T>>failure(parsed.problem().get());
    }

    static <T> GCoreResult<T> invalid() {
        return GCoreResult.failure(GCoreProblem.of("COMMAND_INVALID_USAGE", "gcore.error.command.invalid-usage"));
    }
}
