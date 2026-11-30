// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal.secret;

import java.util.Optional;
import xyz.gortex.gmcplugins.core.config.SecretValue;

/** Ordered source of already redacted secret values. */
public interface SecretSource {
    Optional<SecretValue> find(String key);
}
