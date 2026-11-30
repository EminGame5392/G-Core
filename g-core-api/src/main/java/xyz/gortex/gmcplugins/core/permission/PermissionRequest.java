// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission;

import java.util.Objects;
import java.util.regex.Pattern;

/** Immutable permission query. */
public final class PermissionRequest {
    private static final Pattern NODE =
            Pattern.compile("[a-z0-9][a-z0-9_-]*(?:\\.[a-z0-9][a-z0-9_-]*)+");

    private final PermissionSubject subject;
    private final String node;
    private final PermissionContexts contexts;

    private PermissionRequest(
            PermissionSubject subject, String node, PermissionContexts contexts) {
        this.subject = Objects.requireNonNull(subject, "subject");
        this.node = requireNode(node);
        this.contexts = Objects.requireNonNull(contexts, "contexts");
    }

    public static PermissionRequest of(
            PermissionSubject subject, String node, PermissionContexts contexts) {
        return new PermissionRequest(subject, node, contexts);
    }

    public PermissionSubject subject() {
        return subject;
    }

    public String node() {
        return node;
    }

    public PermissionContexts contexts() {
        return contexts;
    }

    private static String requireNode(String value) {
        Objects.requireNonNull(value, "node");
        if (!NODE.matcher(value).matches()) {
            throw new IllegalArgumentException("node must be a dot-separated lowercase permission");
        }
        return value;
    }
}
