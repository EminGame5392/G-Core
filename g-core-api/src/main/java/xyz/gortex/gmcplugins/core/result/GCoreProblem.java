// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.result;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Describes an expected failure without exposing implementation details. */
public final class GCoreProblem {
    private final String code;
    private final String messageKey;
    private final Map<String, String> context;
    private final String correlationId;

    private GCoreProblem(
            String code,
            String messageKey,
            Map<String, String> context,
            String correlationId) {
        this.code = requireIdentifier(code, "code");
        this.messageKey = requireIdentifier(messageKey, "messageKey");
        this.context = Collections.unmodifiableMap(
                new LinkedHashMap<String, String>(Objects.requireNonNull(context, "context")));
        this.correlationId = correlationId;
    }

    public static GCoreProblem of(String code, String messageKey) {
        return new GCoreProblem(
                code, messageKey, Collections.<String, String>emptyMap(), null);
    }

    public GCoreProblem withContext(Map<String, String> safeContext) {
        return new GCoreProblem(code, messageKey, safeContext, correlationId);
    }

    public GCoreProblem withCorrelationId(String value) {
        return new GCoreProblem(
                code, messageKey, context, requireIdentifier(value, "correlationId"));
    }

    public String code() {
        return code;
    }

    public String messageKey() {
        return messageKey;
    }

    public Map<String, String> context() {
        return context;
    }

    public Optional<String> correlationId() {
        return Optional.ofNullable(correlationId);
    }

    private static String requireIdentifier(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.trim().isEmpty()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }
}
