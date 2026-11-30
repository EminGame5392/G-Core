// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal;

import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import xyz.gortex.gmcplugins.core.platform.PlatformLogger;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Platform logger over the plugin's JUL logger. */
public final class JulPlatformLogger implements PlatformLogger {
    private final Logger logger;

    public JulPlatformLogger(Logger logger) {
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    @Override public void info(String message) { logger.info(message); }

    @Override public void warn(String message, Throwable cause) { logger.log(Level.WARNING, message, cause); }

    @Override public void error(String message, Throwable cause) { logger.log(Level.SEVERE, message, cause); }

    /** Logs a runtime problem by code and correlation id only; problem context may be private. */
    public void problem(GCoreProblem problem) {
        logger.warning("G-Core problem " + problem.code()
                + problem.correlationId().map(id -> " [" + id + "]").orElse(""));
    }
}
