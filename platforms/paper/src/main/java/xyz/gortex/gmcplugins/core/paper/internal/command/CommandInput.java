// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.command;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Pure parsing of platform command input. */
public final class CommandInput {
    private CommandInput() {
        throw new AssertionError("No instances");
    }

    /** Execution tokens: blanks from repeated spaces are dropped. */
    public static List<String> executionTokens(String[] args) {
        List<String> tokens = new ArrayList<String>(args.length);
        for (String arg : args) {
            if (arg != null && !arg.isEmpty()) tokens.add(arg);
        }
        return tokens;
    }

    /** Suggestion tokens: the last token is kept even when empty, it is the one being typed. */
    public static List<String> suggestionTokens(String[] args) {
        if (args.length == 0) return Collections.singletonList("");
        List<String> tokens = executionTokens(Arrays.copyOf(args, args.length - 1));
        tokens.add(args[args.length - 1] == null ? "" : args[args.length - 1]);
        return tokens;
    }

    /**
     * Splits a chat buffer such as {@code "/g-core:alchemy mix sp"}.
     *
     * @return label (lower case, without slash; a {@code namespace:} prefix is kept so that
     *         another plugin's {@code other:alchemy} never resolves to a G-Core command) and
     *         the remaining arguments, or {@code null} while the label itself is being typed
     */
    public static Buffer parseBuffer(String buffer) {
        if (buffer == null) return null;
        String text = buffer.startsWith("/") ? buffer.substring(1) : buffer;
        int space = text.indexOf(' ');
        if (space <= 0) return null;
        String label = text.substring(0, space).toLowerCase(Locale.ROOT);
        String rest = text.substring(space + 1);
        return new Buffer(label, rest.split(" ", -1));
    }

    /** Parsed chat buffer. */
    public static final class Buffer {
        private final String label;
        private final String[] args;

        private Buffer(String label, String[] args) {
            this.label = label;
            this.args = args;
        }

        public String label() { return label; }

        public String[] args() { return args.clone(); }
    }
}
