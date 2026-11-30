// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Splits migration scripts into statements and computes their checksums. */
final class SqlScripts {
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private SqlScripts() {
        throw new AssertionError("No instances");
    }

    /**
     * Normalizes line endings to LF.
     *
     * @param sql script
     * @return script with LF line endings
     */
    static String normalize(String sql) {
        return Objects.requireNonNull(sql, "sql").replace("\r\n", "\n").replace('\r', '\n');
    }

    /**
     * Returns the lower-case SHA-256 hex of the LF-normalized UTF-8 script.
     *
     * @param sql script
     * @return 64 hex characters
     */
    static String checksum(String sql) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(normalize(sql).getBytes(StandardCharsets.UTF_8));
            char[] out = new char[digest.length * 2];
            for (int index = 0; index < digest.length; index++) {
                out[index * 2] = HEX[(digest[index] >> 4) & 0xf];
                out[index * 2 + 1] = HEX[digest[index] & 0xf];
            }
            return new String(out);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by the Java platform", impossible);
        }
    }

    /**
     * Splits a script on semicolons outside of quotes, comments and dollar-quoted strings.
     * Backslash escapes inside quotes are honored only for MySQL and MariaDB.
     * Empty statements and comment-only statements are dropped.
     *
     * @param sql script
     * @param backslashEscapes whether a backslash escapes the next character in quotes
     * @return statements without the trailing semicolon
     */
    static List<String> split(String sql, boolean backslashEscapes) {
        String text = normalize(sql);
        List<String> statements = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        boolean meaningful = false;
        int index = 0;
        int length = text.length();
        while (index < length) {
            char ch = text.charAt(index);
            char next = index + 1 < length ? text.charAt(index + 1) : '\0';
            if (ch == '-' && next == '-') {
                int end = text.indexOf('\n', index);
                end = end < 0 ? length : end;
                current.append(text, index, end);
                index = end;
            } else if (ch == '/' && next == '*') {
                int end = text.indexOf("*/", index + 2);
                end = end < 0 ? length : end + 2;
                current.append(text, index, end);
                index = end;
            } else if (ch == '\'' || ch == '"' || ch == '`') {
                int end = quotedEnd(text, index, ch, backslashEscapes);
                current.append(text, index, end);
                meaningful = true;
                index = end;
            } else if (ch == '$' && dollarTag(text, index) != null) {
                String tag = dollarTag(text, index);
                int end = text.indexOf(tag, index + tag.length());
                end = end < 0 ? length : end + tag.length();
                current.append(text, index, end);
                meaningful = true;
                index = end;
            } else if (ch == ';') {
                if (meaningful) {
                    statements.add(current.toString().trim());
                }
                current.setLength(0);
                meaningful = false;
                index++;
            } else {
                if (!Character.isWhitespace(ch)) {
                    meaningful = true;
                }
                current.append(ch);
                index++;
            }
        }
        if (meaningful) {
            statements.add(current.toString().trim());
        }
        return Collections.unmodifiableList(statements);
    }

    private static int quotedEnd(
            String text, int start, char quote, boolean backslashEscapes) {
        int index = start + 1;
        while (index < text.length()) {
            char ch = text.charAt(index);
            if (backslashEscapes && ch == '\\' && quote != '`' && index + 1 < text.length()) {
                index += 2;
            } else if (ch == quote) {
                if (index + 1 < text.length() && text.charAt(index + 1) == quote) {
                    index += 2;
                } else {
                    return index + 1;
                }
            } else {
                index++;
            }
        }
        return text.length();
    }

    private static String dollarTag(String text, int start) {
        int index = start + 1;
        while (index < text.length()) {
            char ch = text.charAt(index);
            if (ch == '$') {
                return text.substring(start, index + 1);
            }
            boolean valid = ch == '_' || Character.isLetter(ch)
                    || (index > start + 1 && Character.isDigit(ch));
            if (!valid) {
                return null;
            }
            index++;
        }
        return null;
    }
}
