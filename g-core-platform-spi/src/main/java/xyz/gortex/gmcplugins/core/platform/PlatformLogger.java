// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.platform;

/**
 * Minimal logging boundary required during platform bootstrap.
 */
public interface PlatformLogger {
    /**
     * Records an informational message.
     *
     * @param message message text
     */
    void info(String message);

    /**
     * Records a recoverable problem.
     *
     * @param message message text
     * @param cause associated failure
     */
    void warn(String message, Throwable cause);

    /**
     * Records an unrecoverable bootstrap problem.
     *
     * @param message message text
     * @param cause associated failure
     */
    void error(String message, Throwable cause);
}
