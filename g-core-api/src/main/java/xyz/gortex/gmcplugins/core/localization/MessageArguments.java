// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/** Immutable named localization arguments. */
public final class MessageArguments {
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_-]{0,63}");
    private static final MessageArguments EMPTY =
            new MessageArguments(Collections.<String, MessageArgument>emptyMap());

    private final Map<String, MessageArgument> values;

    private MessageArguments(Map<String, MessageArgument> values) {
        LinkedHashMap<String, MessageArgument> copy =
                new LinkedHashMap<String, MessageArgument>(Objects.requireNonNull(values, "values"));
        for (Map.Entry<String, MessageArgument> entry : copy.entrySet()) {
            if (!NAME.matcher(entry.getKey()).matches()) {
                throw new IllegalArgumentException("argument name must match " + NAME.pattern());
            }
            Objects.requireNonNull(entry.getValue(), "argument");
        }
        this.values = Collections.unmodifiableMap(copy);
    }

    public static MessageArguments empty() {
        return EMPTY;
    }

    public static MessageArguments of(Map<String, MessageArgument> values) {
        return new MessageArguments(values);
    }

    public Optional<MessageArgument> get(String name) {
        return Optional.ofNullable(values.get(Objects.requireNonNull(name, "name")));
    }

    public Map<String, MessageArgument> asMap() {
        return values;
    }
}
