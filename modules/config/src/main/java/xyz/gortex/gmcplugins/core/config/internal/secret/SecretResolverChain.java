// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal.secret;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Resolves whole-scalar secret references without logging their values. */
public final class SecretResolverChain {
    private static final Pattern ENVIRONMENT =
            Pattern.compile("\\$\\{ENV:([A-Za-z_][A-Za-z0-9_]*)}");
    private static final Pattern SECRET =
            Pattern.compile("\\$\\{SECRET:([a-z0-9][a-z0-9._-]{0,127})}");

    private final Map<String, String> environment;
    private final List<SecretSource> sources;

    public SecretResolverChain(Map<String, String> environment, List<SecretSource> sources) {
        this.environment = Collections.unmodifiableMap(
                new LinkedHashMap<String, String>(
                        Objects.requireNonNull(environment, "environment")));
        this.sources = Collections.unmodifiableList(
                new ArrayList<SecretSource>(Objects.requireNonNull(sources, "sources")));
        for (SecretSource source : this.sources) {
            Objects.requireNonNull(source, "source");
        }
    }

    public GCoreResult<SecretValue> resolve(String reference) {
        String checked = Objects.requireNonNull(reference, "reference");
        Matcher environmentMatch = ENVIRONMENT.matcher(checked);
        if (environmentMatch.matches()) {
            String value = environment.get(environmentMatch.group(1));
            return value == null
                    ? missing()
                    : GCoreResult.success(SecretValue.of(value.toCharArray()));
        }
        Matcher secretMatch = SECRET.matcher(checked);
        if (secretMatch.matches()) {
            String key = secretMatch.group(1);
            for (SecretSource source : sources) {
                Optional<SecretValue> value = Objects.requireNonNull(
                        source.find(key), "secret source result");
                if (value.isPresent()) {
                    return GCoreResult.success(value.get());
                }
            }
            return missing();
        }
        return GCoreResult.failure(
                GCoreProblem.of("CONFIG_SECRET_FORMAT", "gcore.error.config.secret-format"));
    }

    private static GCoreResult<SecretValue> missing() {
        return GCoreResult.failure(
                GCoreProblem.of("CONFIG_SECRET_MISSING", "gcore.error.config.secret-missing"));
    }
}
