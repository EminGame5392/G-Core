// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization;

import java.util.Objects;

/** Message request independent from a concrete output format. */
public final class LocalizedMessage {
    private final MessageKey key;
    private final MessageArguments arguments;

    private LocalizedMessage(MessageKey key, MessageArguments arguments) {
        this.key = Objects.requireNonNull(key, "key");
        this.arguments = Objects.requireNonNull(arguments, "arguments");
    }

    public static LocalizedMessage of(MessageKey key, MessageArguments arguments) {
        return new LocalizedMessage(key, arguments);
    }

    public MessageKey key() {
        return key;
    }

    public MessageArguments arguments() {
        return arguments;
    }
}
