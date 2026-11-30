// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal.secret;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

class SecretResolverChainTest {
    @Test
    void resolvesEnvironmentAndOrderedSecretSources() {
        Map<String, String> environment = new LinkedHashMap<String, String>();
        environment.put("DATABASE_PASSWORD", "environment-value");
        SecretSource first = key -> Optional.empty();
        SecretSource second = key -> "database".equals(key)
                ? Optional.of(SecretValue.of("source-value".toCharArray()))
                : Optional.empty();
        SecretResolverChain chain = new SecretResolverChain(
                environment, Arrays.asList(first, second));

        GCoreResult<SecretValue> env = chain.resolve("${ENV:DATABASE_PASSWORD}");
        GCoreResult<SecretValue> secret = chain.resolve("${SECRET:database}");

        assertArrayEquals("environment-value".toCharArray(), env.value().get().reveal());
        assertArrayEquals("source-value".toCharArray(), secret.value().get().reveal());
        assertEquals("<redacted>", secret.value().get().toString());
    }

    @Test
    void missingAndEmbeddedReferencesFailWithoutLeakingValues() {
        SecretResolverChain chain = new SecretResolverChain(
                Collections.singletonMap("TOKEN", "super-secret-value"),
                Collections.<SecretSource>emptyList());

        GCoreResult<SecretValue> missing = chain.resolve("${SECRET:missing}");
        GCoreResult<SecretValue> embedded = chain.resolve("prefix-${ENV:TOKEN}");

        assertFalse(missing.isSuccess());
        assertEquals("CONFIG_SECRET_MISSING", missing.problem().get().code());
        assertFalse(embedded.isSuccess());
        assertEquals("CONFIG_SECRET_FORMAT", embedded.problem().get().code());
        assertTrue(missing.problem().get().context().values().stream()
                .noneMatch(value -> value.contains("super-secret-value")));
    }
}
