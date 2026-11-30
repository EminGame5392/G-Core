// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Defines decoding and validation for one configuration value. */
public interface ConfigurationSchema<T> {
    ConfigCodec<T> codec();

    ConfigValidation validate(T value);

    default ConfigValidation validateNode(ConfigNode node) {
        return ConfigValidation.valid();
    }

    default GCoreResult<T> decode(ConfigNode node) {
        ConfigValidation nodeValidation = validateNode(node);
        if (!nodeValidation.isValid()) {
            return GCoreResult.failure(nodeValidation.problems().get(0));
        }
        GCoreResult<T> decoded = codec().decode(node);
        if (!decoded.isSuccess()) {
            return decoded;
        }
        ConfigValidation valueValidation = validate(decoded.value().get());
        return valueValidation.isValid()
                ? decoded
                : GCoreResult.<T>failure(valueValidation.problems().get(0));
    }

    default ConfigNode encode(T value) {
        return codec().encode(value);
    }
}
