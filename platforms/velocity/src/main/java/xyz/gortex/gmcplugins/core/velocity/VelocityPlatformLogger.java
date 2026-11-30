// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.core.velocity;

import org.slf4j.Logger;
import xyz.gortex.gmcplugins.core.platform.PlatformLogger;

record VelocityPlatformLogger(Logger logger) implements PlatformLogger {
    @Override
    public void info(String message) {
        logger.info(message);
    }

    @Override
    public void warn(String message, Throwable cause) {
        logger.warn(message, cause);
    }

    @Override
    public void error(String message, Throwable cause) {
        logger.error(message, cause);
    }
}
